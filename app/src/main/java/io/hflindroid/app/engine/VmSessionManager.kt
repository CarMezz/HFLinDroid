package io.hflindroid.app.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.hflindroid.app.data.AudioBackend
import io.hflindroid.app.data.AudioDevice
import io.hflindroid.app.data.PcKeyMap
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.VmConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.ServerSocket

enum class VmRunState {
    IDLE, STARTING, RUNNING, PAUSED, STOPPING, ERROR
}

class VmSessionManager(
    private val context: Context,
    private val repository: StorageRepository,
    val runtime: QemuRuntime
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var process: Process? = null
    private var startJob: Job? = null
    private var logJob: Job? = null
    private val audioBridge = AudioBridge()
    val performanceTuner = PerformanceTuner(context)
    val qmp = QmpClient()
    val rfb = RfbClient { appendLog(it) }

    private val _state = MutableStateFlow(VmRunState.IDLE)
    val state: StateFlow<VmRunState> = _state.asStateFlow()

    private val _activeVm = MutableStateFlow<VmConfig?>(null)
    val activeVm: StateFlow<VmConfig?> = _activeVm.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _monitorOutput = MutableStateFlow<List<String>>(emptyList())
    val monitorOutput: StateFlow<List<String>> = _monitorOutput.asStateFlow()

    private val _lastCommandLine = MutableStateFlow("")
    val lastCommandLine: StateFlow<String> = _lastCommandLine.asStateFlow()

    private val _pointerX = MutableStateFlow(320f)
    val pointerX: StateFlow<Float> = _pointerX.asStateFlow()

    private val _pointerY = MutableStateFlow(240f)
    val pointerY: StateFlow<Float> = _pointerY.asStateFlow()

    private val _pointerButtons = MutableStateFlow(0)
    val pointerButtons: StateFlow<Int> = _pointerButtons.asStateFlow()

    private val _kvmActive = MutableStateFlow(false)
    val kvmActive: StateFlow<Boolean> = _kvmActive.asStateFlow()

    private val _startedAtMillis = MutableStateFlow(0L)
    val startedAtMillis: StateFlow<Long> = _startedAtMillis.asStateFlow()

    fun startVm(vm: VmConfig) {
        val prevJob = startJob
        val prevProc = process
        prevJob?.cancel()
        startJob = scope.launch {
            cleanupCurrentSession(prevProc)
            _activeVm.value = vm
            _errorMessage.value = null
            _logs.value = emptyList()
            _monitorOutput.value = emptyList()
            _state.value = VmRunState.STARTING
            rfb.targetFps = vm.targetFps

            val settings = repository.settings.value
            if (settings.runInBackgroundService) {
                runCatching {
                    val intent = Intent(context, VmForegroundService::class.java).apply {
                        putExtra(VmForegroundService.EXTRA_VM_NAME, vm.name)
                    }
                    ContextCompat.startForegroundService(context, intent)
                }
            }

            if (vm.isRemoteVncOnly) {
                appendLog("[vnc] Connecting to remote VNC ${vm.remoteHost}:${vm.remotePort}...")
                val res = rfb.connect(vm.remoteHost, vm.remotePort, vm.remotePassword)
                if (res.isSuccess) {
                    _startedAtMillis.value = System.currentTimeMillis()
                    _state.value = VmRunState.RUNNING
                    val (w, h) = rfb.desktopSize.value
                    _pointerX.value = (w / 2f).coerceAtLeast(1f)
                    _pointerY.value = (h / 2f).coerceAtLeast(1f)
                    repository.upsertVm(vm.copy(lastRunMillis = System.currentTimeMillis()))
                } else {
                    fail(res.exceptionOrNull()?.message ?: "Failed to connect to VNC server")
                }
                return@launch
            }

            // Ensure firmware extracted before starting QEMU
            runtime.ensureFirmwareExtracted().onFailure {
                appendLog("[fw] Warning: ${it.message}")
            }

            val qemuBin = runtime.resolveQemuForArch(vm.arch, settings)
            if (qemuBin == null) {
                fail(
                    "QEMU (${vm.arch.binaryKey}) is not bundled in this APK. " +
                        "Build with GitHub Actions variant 'x86_64-only' or 'full', " +
                        "or set an external QEMU path in Settings, or use Remote VNC mode."
                )
                return@launch
            }

            // --- Pre-flight: make sure the ISO is a complete, readable image ---
            if (vm.isoPath.isNotBlank()) {
                val problem = checkIso(File(vm.isoPath))
                if (problem != null) {
                    fail(problem)
                    return@launch
                }
            }

            // --- Auto-create the OS's own virtual disk on first boot ---
            var vm = vm
            if (vm.diskPath.isBlank() || !File(vm.diskPath).exists()) {
                if (runtime.resolveQemuImg(settings) != null) {
                    val safe = vm.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "os" }
                    val diskFile = File(repository.diskDir, "${safe}_${vm.id.take(6)}.qcow2")
                    val gb = vm.allocatedDiskGb.coerceAtLeast(4)
                    appendLog("[disk] Creating ${gb} GB virtual disk: ${diskFile.absolutePath}")
                    runtime.createQcow2Disk(diskFile, gb, settings)
                        .onSuccess {
                            vm = vm.copy(diskPath = diskFile.absolutePath)
                            repository.upsertVm(vm)
                        }
                        .onFailure { appendLog("[disk] Could not create disk: ${it.message}") }
                } else {
                    appendLog("[disk] qemu-img not available, booting without a hard disk")
                }
            }

            val vncPort = findFreePort(vm.vncDisplayPort.coerceIn(5900, 5990))
            val qmpPort = findFreePort(vm.qmpPort.coerceIn(4400, 4990))
            val vmDataDir = File(repository.rootDir, "vm_${vm.id}").apply { mkdirs() }

            val audioFifo = if (vm.audioDevice != AudioDevice.NONE && vm.audioBackend == AudioBackend.FIFO_AUDIOTRACK) {
                File(repository.tmpDir, "audio_${vm.id}.wav").also { fifo ->
                    if (audioBridge.prepareFifo(fifo)) {
                        audioBridge.start(fifo) { appendLog(it) }
                    }
                }
            } else null

            val hwProfile = performanceTuner.detectHardware()
            val tunedVm = if (settings.performanceMode) {
                vm.copy(
                    tcgTbSizeMb = maxOf(vm.tcgTbSizeMb, hwProfile.recommendedTbSizeMb),
                    cpuCores = vm.cpuCores.coerceAtMost(maxOf(2, hwProfile.recommendedCores))
                )
            } else vm
            val rawCmd = QemuCommandBuilder.buildCommand(
                vm = tunedVm,
                runtime = runtime,
                settings = settings,
                vmDataDir = vmDataDir,
                vncPort = vncPort,
                qmpPort = qmpPort,
                audioFifoPath = audioFifo?.absolutePath
            )
            val (cmd, affinityInfo) = performanceTuner.wrapCommandWithTaskset(
                rawCmd,
                enabled = settings.performanceMode && settings.pinToBigCores,
                requestedCores = tunedVm.cpuCores
            )
            if (settings.performanceMode) {
                performanceTuner.acquireWakeLock()
                val availMb = performanceTuner.availableRamMb()
                appendLog("[boost] Performance mode ON (RAM ${hwProfile.totalRamMb}MB, free ~${availMb}MB, safe <= ${hwProfile.safeVmRamMb}MB, cores=${tunedVm.cpuCores}, tb=${tunedVm.tcgTbSizeMb}MB)")
                if (tunedVm.ramMb > availMb) {
                    appendLog("[boost] Warning: VM RAM (${tunedVm.ramMb}MB) > free host RAM (${availMb}MB) — zRAM swapping will slow it down! Lower VM RAM or close background apps.")
                }
                if (affinityInfo != null) {
                    appendLog("[boost] Pinned QEMU with taskset $affinityInfo")
                }
            }
            _lastCommandLine.value = QemuCommandBuilder.formatCommandForPreview(cmd)
            _kvmActive.value = vm.useKvmIfAvailable && runtime.isKvmAvailable()
            appendLog("[qemu] Launching: ${cmd.joinToString(" ")}")

            try {
                val pb = ProcessBuilder(cmd)
                    .directory(vmDataDir)
                    .redirectErrorStream(true)
                val env = pb.environment()
                env["TMPDIR"] = repository.tmpDir.absolutePath
                env["HOME"] = repository.rootDir.absolutePath
                env["LD_LIBRARY_PATH"] = qemuBin.parentFile?.absolutePath ?: ""

                val proc = pb.start()
                process = proc
                _startedAtMillis.value = System.currentTimeMillis()
                repository.upsertVm(vm.copy(lastRunMillis = System.currentTimeMillis()))

                logJob = scope.launch {
                    runCatching {
                        proc.inputStream.bufferedReader().forEachLine { line ->
                            appendLog("[qemu] $line")
                        }
                    }
                    val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                    appendLog("[qemu] Exited with code $exitCode")
                    if (_state.value == VmRunState.RUNNING || _state.value == VmRunState.STARTING || _state.value == VmRunState.PAUSED) {
                        rfb.disconnect()
                        qmp.close()
                        audioBridge.stop()
                        if (exitCode != 0) {
                            fail("QEMU exited with code $exitCode. Check logs in session drawer.")
                        } else {
                            _state.value = VmRunState.IDLE
                            stopForegroundService()
                        }
                    }
                }

                // Wait for VNC & QMP loopback sockets to come up
                var vncOk = false
                repeat(25) {
                    if (proc.isAlive.not()) return@repeat
                    delay(300)
                    if (!vncOk) {
                        val res = rfb.connect("127.0.0.1", vncPort)
                        if (res.isSuccess) {
                            vncOk = true
                            val (w, h) = rfb.desktopSize.value
                            _pointerX.value = (w / 2f).coerceAtLeast(1f)
                            _pointerY.value = (h / 2f).coerceAtLeast(1f)
                        }
                    }
                    if (!qmp.isConnected) {
                        qmp.connect("127.0.0.1", qmpPort, 1200)
                    }
                    if (vncOk && qmp.isConnected) return@repeat
                }

                if (vncOk) {
                    _state.value = VmRunState.RUNNING
                } else if (proc.isAlive) {
                    appendLog("[qemu] Still booting; VNC not ready yet.")
                    _state.value = VmRunState.RUNNING
                }
            } catch (t: Throwable) {
                fail("Failed to start QEMU: ${t.message}")
            }
        }
    }

    private fun checkIso(iso: File): String? {
        if (!iso.exists()) return "ISO file not found:\n${iso.absolutePath}\nRe-add the .iso to the library."
        if (iso.length() < 1_000_000L) {
            return "The ISO is only ${iso.length()} bytes — it was not copied completely.\n" +
                "Delete this OS and add the .iso again."
        }
        return runCatching {
            java.io.RandomAccessFile(iso, "r").use { raf ->
                raf.seek(0x8001)
                val sig = ByteArray(5)
                raf.readFully(sig)
                if (String(sig, Charsets.US_ASCII) != "CD001") {
                    appendLog("[iso] Warning: no ISO9660 signature found, image may be damaged or not an ISO")
                }
            }
            null
        }.getOrElse { "Cannot read the ISO (${it.message}). Check the file and storage permission." }
    }

    private fun fail(msg: String) {
        appendLog("[error] $msg")
        _errorMessage.value = msg
        _state.value = VmRunState.ERROR
        audioBridge.stop()
        stopForegroundService()
    }

    private suspend fun cleanupCurrentSession(existingProc: Process? = process) {
        runCatching {
            if (qmp.isConnected) {
                qmp.quit()
                delay(150)
            }
        }
        rfb.disconnect()
        qmp.close()
        audioBridge.stop()
        performanceTuner.releaseWakeLock()
        runCatching {
            existingProc?.destroy()
            delay(120)
            existingProc?.destroyForcibly()
        }
        if (process === existingProc) {
            process = null
        }
        logJob?.cancel()
        logJob = null
    }

    fun stopVm() {
        _state.value = VmRunState.STOPPING
        startJob?.cancel()
        startJob = null
        val procToStop = process
        scope.launch {
            cleanupCurrentSession(procToStop)
            _state.value = VmRunState.IDLE
            _startedAtMillis.value = 0L
            stopForegroundService()
        }
    }

    fun togglePause() {
        scope.launch {
            if (_state.value == VmRunState.RUNNING) {
                qmp.pause().onSuccess {
                    _state.value = VmRunState.PAUSED
                    appendLog("[qmp] VM paused")
                }
            } else if (_state.value == VmRunState.PAUSED) {
                qmp.resume().onSuccess {
                    _state.value = VmRunState.RUNNING
                    appendLog("[qmp] VM resumed")
                }
            }
        }
    }

    fun sendAcpiPowerDown() {
        scope.launch {
            qmp.systemPowerDown()
                .onSuccess { appendLog("[qmp] Sent ACPI powerdown") }
                .onFailure { appendLog("[qmp] Error: ${it.message}") }
        }
    }

    fun resetVm() {
        scope.launch {
            qmp.systemReset()
                .onSuccess { appendLog("[qmp] System reset") }
                .onFailure { appendLog("[qmp] Error: ${it.message}") }
        }
    }

    fun sendCtrlAltDel() {
        scope.launch {
            if (qmp.isConnected) {
                qmp.sendKeys(listOf("ctrl", "alt", "delete"))
            } else {
                rfb.sendKey(PcKeyMap.keysymOf("ctrl_l"), true)
                rfb.sendKey(PcKeyMap.keysymOf("alt_l"), true)
                rfb.sendKey(PcKeyMap.keysymOf("delete"), true)
                delay(60)
                rfb.sendKey(PcKeyMap.keysymOf("delete"), false)
                rfb.sendKey(PcKeyMap.keysymOf("alt_l"), false)
                rfb.sendKey(PcKeyMap.keysymOf("ctrl_l"), false)
            }
            appendLog("[input] Sent Ctrl+Alt+Del")
        }
    }

    fun runMonitorCommand(cmd: String) {
        if (cmd.isBlank()) return
        scope.launch {
            appendMonitor("> $cmd")
            qmp.hmp(cmd)
                .onSuccess { out -> appendMonitor(out.ifBlank { "(ok)" }) }
                .onFailure { err -> appendMonitor("ERR: ${err.message}") }
        }
    }

    fun swapIso(isoPath: String) {
        scope.launch {
            val res = if (isoPath.isBlank()) qmp.ejectCdrom() else qmp.changeCdrom(isoPath)
            res.onSuccess {
                appendLog("[qmp] CD-ROM updated: ${if (isoPath.isBlank()) "ejected" else File(isoPath).name}")
                _activeVm.value?.let { vm ->
                    val updated = vm.copy(isoPath = isoPath)
                    _activeVm.value = updated
                    repository.upsertVm(updated)
                }
            }.onFailure {
                appendLog("[qmp] CD-ROM swap failed: ${it.message}")
            }
        }
    }

    fun sendKey(keyId: String, down: Boolean) {
        val sym = PcKeyMap.keysymOf(keyId)
        if (sym != 0) rfb.sendKey(sym, down)
    }

    fun sendKeysym(keysym: Int, down: Boolean) {
        rfb.sendKey(keysym, down)
    }

    fun sendCombo(keyIds: List<String>) {
        scope.launch {
            keyIds.forEach { sendKey(it, true) }
            delay(50)
            keyIds.reversed().forEach { sendKey(it, false) }
        }
    }

    fun sendText(text: String) {
        scope.launch {
            for (ch in text) {
                val sym = PcKeyMap.unicodeToKeysym(ch)
                rfb.sendKey(sym, true)
                rfb.sendKey(sym, false)
                delay(4)
            }
        }
    }

    fun movePointerRelative(dx: Float, dy: Float) {
        val (w, h) = rfb.desktopSize.value
        val maxW = (w - 1).coerceAtLeast(1)
        val maxH = (h - 1).coerceAtLeast(1)
        val nx = (_pointerX.value + dx).coerceIn(0f, maxW.toFloat())
        val ny = (_pointerY.value + dy).coerceIn(0f, maxH.toFloat())
        _pointerX.value = nx
        _pointerY.value = ny
        rfb.sendPointer(nx.toInt(), ny.toInt(), _pointerButtons.value)
    }

    fun movePointerAbsolute(fbX: Float, fbY: Float) {
        val (w, h) = rfb.desktopSize.value
        val maxW = (w - 1).coerceAtLeast(1)
        val maxH = (h - 1).coerceAtLeast(1)
        val nx = fbX.coerceIn(0f, maxW.toFloat())
        val ny = fbY.coerceIn(0f, maxH.toFloat())
        _pointerX.value = nx
        _pointerY.value = ny
        rfb.sendPointer(nx.toInt(), ny.toInt(), _pointerButtons.value)
    }

    fun setMouseButton(maskBit: Int, pressed: Boolean) {
        val next = if (pressed) _pointerButtons.value or maskBit else _pointerButtons.value and maskBit.inv()
        _pointerButtons.value = next
        rfb.sendPointer(_pointerX.value.toInt(), _pointerY.value.toInt(), next)
    }

    fun clickMouseButton(maskBit: Int) {
        scope.launch {
            setMouseButton(maskBit, true)
            delay(35)
            setMouseButton(maskBit, false)
        }
    }

    fun scrollWheel(up: Boolean) {
        // RFB button 4 (bit 3 = 8) = wheel up, button 5 (bit 4 = 16) = wheel down
        clickMouseButton(if (up) 8 else 16)
    }

    fun appendLog(line: String) {
        val cur = _logs.value
        _logs.value = (cur + line).takeLast(300)
    }

    private fun appendMonitor(line: String) {
        val cur = _monitorOutput.value
        _monitorOutput.value = (cur + line).takeLast(120)
    }

    private fun findFreePort(preferred: Int): Int {
        runCatching {
            ServerSocket(preferred).use { return preferred }
        }
        return runCatching {
            ServerSocket(0).use { it.localPort }
        }.getOrDefault(preferred)
    }

    private fun stopForegroundService() {
        runCatching {
            context.stopService(Intent(context, VmForegroundService::class.java))
        }
    }
}
