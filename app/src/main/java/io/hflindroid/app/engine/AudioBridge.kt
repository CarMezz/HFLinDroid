package io.hflindroid.app.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean

class AudioBridge {
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private var fifoFile: File? = null

    fun prepareFifo(path: File): Boolean = runCatching {
        path.parentFile?.mkdirs()
        if (path.exists()) path.delete()
        Os.mkfifo(path.absolutePath, 0x1B6) // 0666
        fifoFile = path
        true
    }.getOrDefault(false)

    fun start(fifo: File, onLog: (String) -> Unit) {
        if (running.getAndSet(true)) return
        fifoFile = fifo
        workerThread = Thread({
            try {
                val sampleRate = 44100
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(8192)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                audioTrack = track
                track.play()

                // Open O_RDWR so QEMU's O_WRONLY open never blocks startup
                val fd = Os.open(fifo.absolutePath, OsConstants.O_RDWR, 0)
                FileInputStream(fd).use { input ->
                    val header = ByteArray(44)
                    var headerRead = 0
                    while (running.get() && headerRead < 44) {
                        val n = input.read(header, headerRead, 44 - headerRead)
                        if (n <= 0) break
                        headerRead += n
                    }
                    val buf = ByteArray(4096)
                    while (running.get()) {
                        val n = input.read(buf)
                        if (n > 0) {
                            track.write(buf, 0, n)
                        } else if (n < 0) {
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    onLog("[audio] Stopped: ${t.message}")
                }
            } finally {
                runCatching { audioTrack?.stop() }
                runCatching { audioTrack?.release() }
                audioTrack = null
            }
        }, "HFLinDroid-Audio").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        runCatching { workerThread?.interrupt() }
        workerThread = null
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null
        runCatching { fifoFile?.delete() }
        fifoFile = null
    }
}
