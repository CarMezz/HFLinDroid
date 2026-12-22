package io.hflindroid.app.engine

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin RFB 3.8 (VNC) client tailored for low-latency localhost QEMU
 * and remote VNC servers.
 * Supported encodings: Raw (0), CopyRect (1), Hextile (5), Zlib (6),
 * DesktopSize (-223), RichCursor (-239).
 */
class RfbClient(
    private val onLog: (String) -> Unit
) {
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null
    private val writeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "HFLinDroid-RFB-Tx").apply { isDaemon = true }
    }
    private var readThread: Thread? = null
    private val connectedFlag = AtomicBoolean(false)

    private val frameLock = Any()
    private var pixels = IntArray(0)
    private var bitmap: Bitmap? = null
    private var fbWidth = 0
    private var fbHeight = 0
    private var cursorBitmap: Bitmap? = null
    private var cursorHotX = 0
    private var cursorHotY = 0
    private val zlibInflater = Inflater()
    private var dirtyL = Int.MAX_VALUE
    private var dirtyT = Int.MAX_VALUE
    private var dirtyR = -1
    private var dirtyB = -1

    private fun markDirty(x: Int, y: Int, w: Int, h: Int) {
        if (x < dirtyL) dirtyL = x
        if (y < dirtyT) dirtyT = y
        if (x + w > dirtyR) dirtyR = x + w
        if (y + h > dirtyB) dirtyB = y + h
    }

    private fun flushDirty() {
        synchronized(frameLock) {
            val bmp = bitmap
            if (bmp != null && dirtyR > dirtyL && dirtyB > dirtyT && fbWidth > 0) {
                val l = dirtyL.coerceIn(0, fbWidth)
                val tp = dirtyT.coerceIn(0, fbHeight)
                val r = dirtyR.coerceIn(0, fbWidth)
                val b = dirtyB.coerceIn(0, fbHeight)
                if (r > l && b > tp) {
                    bmp.setPixels(pixels, tp * fbWidth + l, fbWidth, l, tp, r - l, b - tp)
                }
            }
            dirtyL = Int.MAX_VALUE; dirtyT = Int.MAX_VALUE; dirtyR = -1; dirtyB = -1
        }
    }

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _frameVersion = MutableStateFlow(0L)
    val frameVersion: StateFlow<Long> = _frameVersion.asStateFlow()

    private val _fps = MutableStateFlow(0)
    val fps: StateFlow<Int> = _fps.asStateFlow()

    private val _desktopSize = MutableStateFlow(0 to 0)
    val desktopSize: StateFlow<Pair<Int, Int>> = _desktopSize.asStateFlow()

    private val _serverName = MutableStateFlow("")
    val serverName: StateFlow<String> = _serverName.asStateFlow()

    var targetFps: Int = 30
    @Volatile
    var lastClipboardText: String = ""

    fun snapshotBitmap(block: (bmp: Bitmap?, width: Int, height: Int, cursor: Bitmap?, hotX: Int, hotY: Int) -> Unit) {
        synchronized(frameLock) {
            block(bitmap, fbWidth, fbHeight, cursorBitmap, cursorHotX, cursorHotY)
        }
    }

    fun connect(
        host: String,
        port: Int,
        password: String = "",
        timeoutMs: Int = 4000,
        isLocal: Boolean = (host == "127.0.0.1" || host == "localhost")
    ): Result<Unit> {
        disconnect()
        return runCatching {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.tcpNoDelay = true
            s.soTimeout = 15000
            val dis = DataInputStream(BufferedInputStream(s.getInputStream(), 128 * 1024))
            val dos = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 16 * 1024))

            // 1. ProtocolVersion
            val verBytes = ByteArray(12)
            dis.readFully(verBytes)
            val serverVer = String(verBytes, Charsets.US_ASCII).trim()
            if (!serverVer.startsWith("RFB ")) {
                s.close()
                error("Invalid RFB server banner: $serverVer")
            }
            val minor = serverVer.substringAfter('.').take(3).toIntOrNull() ?: 8
            val use38 = minor >= 8
            val clientVer = if (use38) "RFB 003.008\n" else "RFB 003.003\n"
            dos.write(clientVer.toByteArray(Charsets.US_ASCII))
            dos.flush()

            // 2. Security handshake
            if (use38) {
                val count = dis.readUnsignedByte()
                if (count == 0) {
                    val reason = readUtf8String(dis)
                    s.close()
                    error("VNC rejected: $reason")
                }
                val types = ByteArray(count)
                dis.readFully(types)
                val chosen = when {
                    types.contains(1.toByte()) -> 1
                    types.contains(2.toByte()) -> 2
                    else -> {
                        s.close()
                        error("Unsupported VNC auth types: ${types.joinToString()}")
                    }
                }
                dos.writeByte(chosen)
                dos.flush()
                if (chosen == 2) {
                    performVncAuth(dis, dos, password)
                }
                val secResult = dis.readInt()
                if (secResult != 0) {
                    val reason = runCatching { readUtf8String(dis) }.getOrDefault("auth failed")
                    s.close()
                    error("VNC auth failed: $reason")
                }
            } else {
                val secType = dis.readInt()
                if (secType == 0) {
                    error("VNC rejected: ${readUtf8String(dis)}")
                } else if (secType == 2) {
                    performVncAuth(dis, dos, password)
                    if (dis.readInt() != 0) error("VNC auth failed")
                }
            }

            // 3. ClientInit (shared = 1)
            dos.writeByte(1)
            dos.flush()

            // 4. ServerInit
            val width = dis.readUnsignedShort()
            val height = dis.readUnsignedShort()
            val serverPf = ByteArray(16)
            dis.readFully(serverPf)
            val name = readUtf8String(dis)
            _serverName.value = name

            resizeFramebuffer(width, height)

            // 5. SetPixelFormat: 32bpp, LE, TrueColor, 8-8-8 RGB
            dos.writeByte(0) // msg type SetPixelFormat
            dos.writeByte(0); dos.writeByte(0); dos.writeByte(0) // padding
            dos.writeByte(32) // bits-per-pixel
            dos.writeByte(24) // depth
            dos.writeByte(0)  // big-endian-flag = false
            dos.writeByte(1)  // true-colour-flag = true
            dos.writeShort(255) // red-max
            dos.writeShort(255) // green-max
            dos.writeShort(255) // blue-max
            dos.writeByte(16) // red-shift
            dos.writeByte(8)  // green-shift
            dos.writeByte(0)  // blue-shift
            dos.writeByte(0); dos.writeByte(0); dos.writeByte(0) // padding

            // 6. SetEncodings
            // On localhost (127.0.0.1), skip Zlib because compressing/decompressing wastes CPU
            val encodings = if (isLocal) {
                intArrayOf(
                    1,    // CopyRect
                    5,    // Hextile
                    0,    // Raw
                    -223, // DesktopSize
                    -239  // RichCursor
                )
            } else {
                intArrayOf(
                    1,    // CopyRect
                    6,    // Zlib
                    5,    // Hextile
                    0,    // Raw
                    -223, // DesktopSize
                    -239  // RichCursor
                )
            }
            dos.writeByte(2) // msg type SetEncodings
            dos.writeByte(0) // pad
            dos.writeShort(encodings.size)
            for (enc in encodings) {
                dos.writeInt(enc)
            }
            dos.flush()

            s.soTimeout = 0 // static screen = no updates for a long time; that's not an error
            socket = s
            input = dis
            output = dos
            zlibInflater.reset()
            connectedFlag.set(true)
            _connected.value = true
            onLog("[rfb] Connected to $host:$port ($name, ${width}x${height})")

            startReadLoop(dis)
            requestUpdate(incremental = false)
        }
    }

    private fun startReadLoop(dis: DataInputStream) {
        readThread = Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) }
            var framesInWindow = 0
            var windowStart = System.currentTimeMillis()
            var lastUpdateReq = 0L
            try {
                while (connectedFlag.get()) {
                    val msgType = dis.readUnsignedByte()
                    when (msgType) {
                        0 -> { // FramebufferUpdate
                            dis.readUnsignedByte() // padding
                            val rectCount = dis.readUnsignedShort()
                            val changed = handleFramebufferUpdate(dis, rectCount)
                            if (changed) {
                                _frameVersion.value = _frameVersion.value + 1L
                                framesInWindow++
                            }
                            val now = System.currentTimeMillis()
                            if (now - windowStart >= 1000L) {
                                _fps.value = framesInWindow
                                framesInWindow = 0
                                windowStart = now
                            }
                            val minInterval = (1000L / targetFps.coerceIn(5, 60))
                            val waitMs = minInterval - (now - lastUpdateReq)
                            if (waitMs > 2L) Thread.sleep(waitMs.coerceAtMost(50L))
                            lastUpdateReq = System.currentTimeMillis()
                            requestUpdate(incremental = true)
                        }
                        1 -> { // SetColourMapEntries
                            dis.readUnsignedByte()
                            dis.readUnsignedShort()
                            val numColors = dis.readUnsignedShort()
                            dis.skipBytes(numColors * 6)
                        }
                        2 -> { /* Bell */ }
                        3 -> { // ServerCutText
                            dis.readUnsignedByte(); dis.readUnsignedByte(); dis.readUnsignedByte()
                            lastClipboardText = readUtf8String(dis)
                        }
                        else -> {
                            onLog("[rfb] Unknown message type: $msgType")
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (connectedFlag.get()) {
                    onLog("[rfb] Disconnected: ${t.message}")
                }
            } finally {
                if (connectedFlag.getAndSet(false)) {
                    _connected.value = false
                    _fps.value = 0
                    runCatching { socket?.close() }
                }
            }
        }, "HFLinDroid-RFB-Rx").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleFramebufferUpdate(dis: DataInputStream, rectCount: Int): Boolean {
        var anyPixels = false
        for (i in 0 until rectCount) {
            val x = dis.readUnsignedShort()
            val y = dis.readUnsignedShort()
            val w = dis.readUnsignedShort()
            val h = dis.readUnsignedShort()
            val enc = dis.readInt()
            when (enc) {
                0 -> { // Raw
                    decodeRaw(dis, x, y, w, h)
                    anyPixels = true
                }
                1 -> { // CopyRect
                    val srcX = dis.readUnsignedShort()
                    val srcY = dis.readUnsignedShort()
                    decodeCopyRect(srcX, srcY, x, y, w, h)
                    anyPixels = true
                }
                5 -> { // Hextile
                    decodeHextile(dis, x, y, w, h)
                    anyPixels = true
                }
                6 -> { // Zlib
                    decodeZlib(dis, x, y, w, h)
                    anyPixels = true
                }
                -223 -> { // DesktopSize
                    resizeFramebuffer(w, h)
                    anyPixels = true
                }
                -239 -> { // RichCursor
                    decodeRichCursor(dis, x, y, w, h)
                    anyPixels = true
                }
                else -> {
                    onLog("[rfb] Unsupported encoding $enc")
                    throw IllegalStateException("Unsupported RFB encoding $enc")
                }
            }
        }
        flushDirty()
        return anyPixels
    }

    private fun resizeFramebuffer(width: Int, height: Int) {
        val w = width.coerceIn(1, 4096)
        val h = height.coerceIn(1, 4096)
        synchronized(frameLock) {
            fbWidth = w
            fbHeight = h
            pixels = IntArray(w * h) { 0xFF000000.toInt() }
            bitmap?.recycle()
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap?.setPixels(pixels, 0, w, 0, 0, w, h)
        }
        _desktopSize.value = w to h
    }

    private fun decodeRaw(dis: DataInputStream, x: Int, y: Int, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val buf = ByteArray(w * h * 4)
        dis.readFully(buf)
        writePixelsFromBuffer(buf, 0, x, y, w, h)
    }

    private fun decodeZlib(dis: DataInputStream, x: Int, y: Int, w: Int, h: Int) {
        val compLen = dis.readInt()
        if (compLen <= 0 || w <= 0 || h <= 0) return
        val comp = ByteArray(compLen)
        dis.readFully(comp)
        val outSize = w * h * 4
        val raw = ByteArray(outSize)
        zlibInflater.setInput(comp)
        var offset = 0
        while (offset < outSize) {
            val n = zlibInflater.inflate(raw, offset, outSize - offset)
            if (n <= 0) {
                if (zlibInflater.needsInput() || zlibInflater.finished()) break
            }
            offset += n
        }
        writePixelsFromBuffer(raw, 0, x, y, w, h)
    }

    private fun decodeCopyRect(srcX: Int, srcY: Int, dstX: Int, dstY: Int, w: Int, h: Int) {
        synchronized(frameLock) {
            val bmp = bitmap ?: return
            if (dstX < 0 || dstY < 0 || dstX + w > fbWidth || dstY + h > fbHeight) return
            if (srcX < 0 || srcY < 0 || srcX + w > fbWidth || srcY + h > fbHeight) return
            val temp = IntArray(w * h)
            for (row in 0 until h) {
                System.arraycopy(pixels, (srcY + row) * fbWidth + srcX, temp, row * w, w)
            }
            for (row in 0 until h) {
                System.arraycopy(temp, row * w, pixels, (dstY + row) * fbWidth + dstX, w)
            }
            markDirty(dstX, dstY, w, h)
        }
    }

    private fun decodeHextile(dis: DataInputStream, rx: Int, ry: Int, rw: Int, rh: Int) {
        var bg = 0xFF000000.toInt()
        var fg = 0xFFFFFFFF.toInt()
        val tileBuf = ByteArray(16 * 16 * 4)
        var ty = ry
        while (ty < ry + rh) {
            val th = minOf(16, ry + rh - ty)
            var tx = rx
            while (tx < rx + rw) {
                val tw = minOf(16, rx + rw - tx)
                val sub = dis.readUnsignedByte()
                if ((sub and 1) != 0) {
                    val len = tw * th * 4
                    dis.readFully(tileBuf, 0, len)
                    writePixelsFromBuffer(tileBuf, 0, tx, ty, tw, th)
                } else {
                    if ((sub and 2) != 0) bg = readPixelLe(dis)
                    synchronized(frameLock) {
                        fillRectLocked(tx, ty, tw, th, bg)
                    }
                    if ((sub and 4) != 0) fg = readPixelLe(dis)
                    if ((sub and 8) != 0) {
                        val nSub = dis.readUnsignedByte()
                        val colored = (sub and 16) != 0
                        synchronized(frameLock) {
                            for (s in 0 until nSub) {
                                val col = if (colored) readPixelLe(dis) else fg
                                val xy = dis.readUnsignedByte()
                                val wh = dis.readUnsignedByte()
                                val sx = tx + (xy ushr 4)
                                val sy = ty + (xy and 0x0F)
                                val sw = (wh ushr 4) + 1
                                val sh = (wh and 0x0F) + 1
                                fillRectLocked(sx, sy, sw, sh, col)
                            }
                            markDirty(tx, ty, tw, th)
                        }
                    } else {
                        synchronized(frameLock) {
                            markDirty(tx, ty, tw, th)
                        }
                    }
                }
                tx += 16
            }
            ty += 16
        }
    }

    private fun decodeRichCursor(dis: DataInputStream, hotX: Int, hotY: Int, w: Int, h: Int) {
        if (w == 0 || h == 0) {
            synchronized(frameLock) {
                cursorBitmap?.recycle()
                cursorBitmap = null
            }
            return
        }
        val pixBytes = ByteArray(w * h * 4)
        dis.readFully(pixBytes)
        val maskRowBytes = (w + 7) / 8
        val mask = ByteArray(maskRowBytes * h)
        dis.readFully(mask)
        val cPixels = IntArray(w * h)
        for (row in 0 until h) {
            for (col in 0 until w) {
                val maskByte = mask[row * maskRowBytes + col / 8].toInt() and 0xFF
                val bit = (maskByte ushr (7 - (col % 8))) and 1
                val i = (row * w + col) * 4
                if (bit == 1) {
                    val b = pixBytes[i].toInt() and 0xFF
                    val g = pixBytes[i + 1].toInt() and 0xFF
                    val r = pixBytes[i + 2].toInt() and 0xFF
                    cPixels[row * w + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    cPixels[row * w + col] = 0
                }
            }
        }
        synchronized(frameLock) {
            cursorBitmap?.recycle()
            cursorBitmap = Bitmap.createBitmap(cPixels, w, h, Bitmap.Config.ARGB_8888)
            cursorHotX = hotX
            cursorHotY = hotY
        }
    }

    private fun writePixelsFromBuffer(buf: ByteArray, offset: Int, x: Int, y: Int, w: Int, h: Int) {
        synchronized(frameLock) {
            val bmp = bitmap ?: return
            if (fbWidth <= 0 || fbHeight <= 0) return
            val clampedW = minOf(w, fbWidth - x)
            val clampedH = minOf(h, fbHeight - y)
            if (x < 0 || y < 0 || clampedW <= 0 || clampedH <= 0) return
            var idx = offset
            for (row in 0 until h) {
                val dstRow = (y + row) * fbWidth
                for (col in 0 until w) {
                    if (row < clampedH && col < clampedW) {
                        val b = buf[idx].toInt() and 0xFF
                        val g = buf[idx + 1].toInt() and 0xFF
                        val r = buf[idx + 2].toInt() and 0xFF
                        pixels[dstRow + x + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    idx += 4
                }
            }
            markDirty(x, y, clampedW, clampedH)
        }
    }

    private fun fillRectLocked(x: Int, y: Int, w: Int, h: Int, color: Int) {
        val x0 = x.coerceIn(0, fbWidth)
        val y0 = y.coerceIn(0, fbHeight)
        val x1 = (x + w).coerceIn(0, fbWidth)
        val y1 = (y + h).coerceIn(0, fbHeight)
        for (row in y0 until y1) {
            val base = row * fbWidth
            for (col in x0 until x1) {
                pixels[base + col] = color
            }
        }
    }

    private fun readPixelLe(dis: DataInputStream): Int {
        val b = dis.readUnsignedByte()
        val g = dis.readUnsignedByte()
        val r = dis.readUnsignedByte()
        dis.readUnsignedByte()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun readUtf8String(dis: DataInputStream): String {
        val len = dis.readInt().coerceIn(0, 1024 * 1024)
        if (len == 0) return ""
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun performVncAuth(dis: DataInputStream, dos: DataOutputStream, password: String) {
        val challenge = ByteArray(16)
        dis.readFully(challenge)
        val keyBytes = ByteArray(8)
        val passBytes = password.toByteArray(Charsets.ISO_8859_1)
        for (i in 0 until 8) {
            val raw = if (i < passBytes.size) passBytes[i].toInt() and 0xFF else 0
            // RFB DES reverses the bit order of each key byte
            var rev = 0
            for (b in 0 until 8) {
                rev = (rev shl 1) or ((raw ushr b) and 1)
            }
            keyBytes[i] = rev.toByte()
        }
        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "DES"))
        val encrypted = cipher.doFinal(challenge)
        dos.write(encrypted)
        dos.flush()
    }

    fun requestUpdate(incremental: Boolean) {
        if (!connectedFlag.get()) return
        val w = fbWidth
        val h = fbHeight
        if (w <= 0 || h <= 0) return
        writeExecutor.execute {
            runCatching {
                val dos = output ?: return@execute
                dos.writeByte(3) // FramebufferUpdateRequest
                dos.writeByte(if (incremental) 1 else 0)
                dos.writeShort(0)
                dos.writeShort(0)
                dos.writeShort(w)
                dos.writeShort(h)
                dos.flush()
            }
        }
    }

    fun sendKey(keysym: Int, down: Boolean) {
        if (!connectedFlag.get() || keysym == 0) return
        writeExecutor.execute {
            runCatching {
                val dos = output ?: return@execute
                dos.writeByte(4) // KeyEvent
                dos.writeByte(if (down) 1 else 0)
                dos.writeShort(0) // padding
                dos.writeInt(keysym)
                dos.flush()
            }
        }
    }

    fun sendPointer(x: Int, y: Int, buttonMask: Int) {
        if (!connectedFlag.get()) return
        val cx = x.coerceIn(0, (fbWidth - 1).coerceAtLeast(0))
        val cy = y.coerceIn(0, (fbHeight - 1).coerceAtLeast(0))
        writeExecutor.execute {
            runCatching {
                val dos = output ?: return@execute
                dos.writeByte(5) // PointerEvent
                dos.writeByte(buttonMask and 0xFF)
                dos.writeShort(cx)
                dos.writeShort(cy)
                dos.flush()
            }
        }
    }

    fun sendClientCutText(text: String) {
        if (!connectedFlag.get()) return
        val bytes = text.toByteArray(Charsets.ISO_8859_1)
        writeExecutor.execute {
            runCatching {
                val dos = output ?: return@execute
                dos.writeByte(6)
                dos.writeByte(0); dos.writeByte(0); dos.writeByte(0)
                dos.writeInt(bytes.size)
                dos.write(bytes)
                dos.flush()
            }
        }
    }

    fun disconnect() {
        connectedFlag.set(false)
        _connected.value = false
        _fps.value = 0
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
        runCatching { readThread?.interrupt() }
        readThread = null
    }
}
