package io.hflindroid.app.engine

import io.hflindroid.app.data.AppSettings
import io.hflindroid.app.data.AudioBackend
import io.hflindroid.app.data.AudioDevice
import io.hflindroid.app.data.BootOrder
import io.hflindroid.app.data.DiskInterface
import io.hflindroid.app.data.FirmwareMode
import io.hflindroid.app.data.PointerDeviceMode
import io.hflindroid.app.data.UsbController
import io.hflindroid.app.data.VmArch
import io.hflindroid.app.data.VmConfig
import java.io.File

object QemuCommandBuilder {

    fun buildCommand(
        vm: VmConfig,
        runtime: QemuRuntime,
        settings: AppSettings,
        vmDataDir: File,
        vncPort: Int,
        qmpPort: Int,
        audioFifoPath: String? = null
    ): List<String> {
        val bin = runtime.resolveQemuForArch(vm.arch, settings)?.absolutePath
            ?: vm.arch.binaryKey
        val shareDir = runtime.resolveShareDir(settings)
        val args = mutableListOf(bin)
        val cacheMode = if (settings.performanceMode) "unsafe" else vm.diskCache.qemuCache
        val aioMode = if (settings.performanceMode) ",aio=threads" else ""

        args += listOf("-name", vm.name.ifBlank { "HFLinDroid" })
        if (shareDir.exists()) {
            args += listOf("-L", shareDir.absolutePath)
        }

        // Machine & Acceleration
        val kvmActive = vm.useKvmIfAvailable && runtime.isKvmAvailable()
        if (kvmActive) {
            args += listOf("-machine", "${vm.machine},accel=kvm")
            args += listOf("-cpu", "host")
        } else {
            val mttcg = if (vm.enableMttcg) "multi" else "single"
            args += listOf("-machine", "${vm.machine}")
            args += listOf("-accel", "tcg,thread=$mttcg,tb-size=${vm.tcgTbSizeMb.coerceIn(64, 1024)}")
            val safeCpu = if (vm.cpuModel == "host") {
                if (vm.arch == VmArch.AARCH64) "cortex-a76" else "max"
            } else {
                vm.cpuModel.ifBlank { if (vm.arch == VmArch.AARCH64) "cortex-a76" else "max" }
            }
            val tcgCpu = if (
                settings.performanceMode && vm.arch == VmArch.X86_64 &&
                safeCpu == "max" && vm.presetId != "steamos"
            ) "qemu64,+ssse3,+sse4.1,+sse4.2,+popcnt,+cx16" else safeCpu
            args += listOf("-cpu", tcgCpu)
        }

        val cores = vm.cpuCores.coerceIn(1, 16)
        val threads = vm.cpuThreads.coerceIn(1, 4)
        args += listOf("-smp", "cores=$cores,threads=$threads,sockets=1")
        args += listOf("-m", "${vm.ramMb.coerceIn(128, 16384)}")

        if (vm.enableBalloon) {
            args += listOf("-device", "virtio-balloon-pci")
        }

        // Firmware (SeaBIOS or UEFI OVMF/EDK2)
        if (vm.firmware == FirmwareMode.UEFI) {
            val codeFile = runtime.uefiCodeFile(settings, vm.arch)
            val varsTpl = runtime.uefiVarsTemplateFile(settings, vm.arch)
            if (codeFile != null) {
                args += listOf("-drive", "if=pflash,format=raw,readonly=on,file=${codeFile.absolutePath}")
                if (varsTpl != null) {
                    vmDataDir.mkdirs()
                    val varsCopy = File(vmDataDir, "uefi_vars.fd")
                    if (!varsCopy.exists()) {
                        runCatching { varsTpl.copyTo(varsCopy, overwrite = true) }
                    }
                    if (varsCopy.exists()) {
                        args += listOf("-drive", "if=pflash,format=raw,file=${varsCopy.absolutePath}")
                    }
                }
            }
        }

        // Boot order & menu
        val menuOpt = if (vm.bootOrder == BootOrder.MENU) ",menu=on" else ",menu=off"
        args += listOf("-boot", "order=${vm.bootOrder.qemuFlag}$menuOpt")

        // Optional direct Linux kernel boot
        if (vm.kernelPath.isNotBlank() && File(vm.kernelPath).exists()) {
            args += listOf("-kernel", vm.kernelPath)
            if (vm.initrdPath.isNotBlank() && File(vm.initrdPath).exists()) {
                args += listOf("-initrd", vm.initrdPath)
            }
            if (vm.kernelCmdline.isNotBlank()) {
                args += listOf("-append", vm.kernelCmdline)
            }
        }

        // Primary disk
        if (vm.diskPath.isNotBlank() && File(vm.diskPath).exists()) {
            val fmt = guessDiskFormat(vm.diskPath)
            val discard = if (vm.enableDiscard) ",discard=unmap" else ""
            when (vm.diskInterface) {
                DiskInterface.NVME -> {
                    args += listOf(
                        "-drive",
                        "file=${vm.diskPath},if=none,id=nvme0,format=$fmt,cache=$cacheMode$aioMode$discard"
                    )
                    args += listOf("-device", "nvme,serial=HFLINDROID0,drive=nvme0")
                }
                DiskInterface.SATA, DiskInterface.IDE -> {
                    args += listOf(
                        "-drive",
                        "file=${vm.diskPath},if=none,id=hd0,format=$fmt,cache=$cacheMode$aioMode$discard"
                    )
                    args += listOf("-device", "ide-hd,drive=hd0")
                }
                else -> {
                    args += listOf(
                        "-drive",
                        "file=${vm.diskPath},if=${vm.diskInterface.qemuIf},media=disk,format=$fmt,cache=$cacheMode$aioMode$discard"
                    )
                }
            }
        }

        // Secondary disk
        if (vm.secondaryDiskPath.isNotBlank() && File(vm.secondaryDiskPath).exists()) {
            val fmt = guessDiskFormat(vm.secondaryDiskPath)
            args += listOf(
                "-drive",
                "file=${vm.secondaryDiskPath},if=virtio,media=disk,format=$fmt,cache=$cacheMode"
            )
        }

        // Shared host folder via VVFAT (no virtiofsd required!)
        if (vm.sharedFolderPath.isNotBlank() && File(vm.sharedFolderPath).isDirectory) {
            val rw = if (vm.sharedFolderWritable) "rw:" else ""
            args += listOf("-drive", "file=fat:${rw}${vm.sharedFolderPath},format=raw,if=virtio")
        }

        // ISO CD-ROM (attached via named block id 'cdrom0' so hot-swap works via QMP/HMP)
        if (vm.isoPath.isNotBlank() && File(vm.isoPath).exists()) {
            if (vm.arch == VmArch.AARCH64) {
                args += listOf("-device", "virtio-scsi-pci,id=scsi0")
                args += listOf("-drive", "file=${vm.isoPath},id=cdrom0,if=none,media=cdrom,format=raw,readonly=on")
                args += listOf("-device", "scsi-cd,bus=scsi0.0,drive=cdrom0")
            } else {
                args += listOf("-drive", "file=${vm.isoPath},id=cdrom0,if=none,media=cdrom,format=raw,readonly=on")
                args += listOf("-device", "ide-cd,drive=cdrom0")
            }
        }

        // USB & Pointer device
        if (vm.usbController != UsbController.NONE) {
            args += listOf("-device", vm.usbController.qemuDevice)
            args += listOf("-device", "usb-kbd")
            if (vm.pointerDevice == PointerDeviceMode.USB_TABLET) {
                args += listOf("-device", "usb-tablet")
            } else {
                args += listOf("-device", "usb-mouse")
            }
        }

        // Graphics
        if (vm.arch == VmArch.AARCH64 && vm.vga.qemuDevice == "ramfb") {
            args += listOf("-device", "ramfb")
        } else {
            args += listOf("-vga", vm.vga.qemuDevice)
        }

        // Display via loopback VNC (display number = port - 5900)
        val vncDisplay = (vncPort - 5900).coerceAtLeast(0)
        args += listOf("-display", "none")
        args += listOf("-vnc", "127.0.0.1:$vncDisplay,lossy=off")

        // QMP JSON control socket
        args += listOf("-qmp", "tcp:127.0.0.1:$qmpPort,server=on,wait=off")

        // RTC
        args += listOf("-rtc", "base=utc,clock=host")

        // Networking (SLIRP User NAT + custom port forwarding)
        if (vm.networkEnabled) {
            val dnsOpt = if (vm.customDns.isNotBlank()) ",dns=${vm.customDns.trim()}" else ""
            val forwards = vm.portForwards.joinToString("") { pf ->
                ",hostfwd=${pf.protocol}::${pf.hostPort}-:${pf.guestPort}"
            }
            args += listOf("-netdev", "user,id=net0$dnsOpt$forwards")
            args += listOf("-device", "${vm.nicModel.qemuModel},netdev=net0")
        } else {
            args += listOf("-nic", "none")
        }

        // Audio
        if (vm.audioDevice != AudioDevice.NONE && vm.audioBackend != AudioBackend.NONE) {
            when (vm.audioBackend) {
                AudioBackend.FIFO_AUDIOTRACK -> {
                    if (!audioFifoPath.isNullOrBlank()) {
                        args += listOf(
                            "-audiodev",
                            "wav,id=snd0,path=$audioFifoPath,out.frequency=44100,out.channels=2,out.format=s16"
                        )
                        addSoundDevice(args, vm.audioDevice)
                    }
                }
                AudioBackend.PULSE_TCP -> {
                    args += listOf(
                        "-audiodev",
                        "pa,id=snd0,server=tcp:${vm.pulseTcpServer}"
                    )
                    addSoundDevice(args, vm.audioDevice)
                }
                AudioBackend.NONE -> Unit
            }
        }

        // Extra user raw flags
        if (vm.extraArgs.isNotBlank()) {
            args.addAll(splitShellArgs(vm.extraArgs))
        }

        return args
    }

    private fun addSoundDevice(args: MutableList<String>, dev: AudioDevice) {
        when (dev) {
            AudioDevice.AC97 -> args += listOf("-device", "AC97,audiodev=snd0")
            AudioDevice.HDA -> {
                args += listOf("-device", "intel-hda")
                args += listOf("-device", "hda-duplex,audiodev=snd0")
            }
            AudioDevice.ES1370 -> args += listOf("-device", "ES1370,audiodev=snd0")
            AudioDevice.SB16 -> args += listOf("-device", "sb16,audiodev=snd0")
            AudioDevice.NONE -> Unit
        }
    }

    private fun guessDiskFormat(path: String): String {
        val low = path.lowercase()
        return when {
            low.endsWith(".qcow2") || low.endsWith(".qcow") -> "qcow2"
            low.endsWith(".vmdk") -> "vmdk"
            low.endsWith(".vhdx") -> "vhdx"
            low.endsWith(".vpc") || low.endsWith(".vhd") -> "vpc"
            else -> "raw"
        }
    }

    fun formatCommandForPreview(args: List<String>): String =
        args.joinToString(" \\\n  ") { arg ->
            if (arg.contains(' ') || arg.contains(',')) "\"$arg\"" else arg
        }

    fun splitShellArgs(raw: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false
        for (ch in raw) {
            when {
                escaped -> {
                    cur.append(ch)
                    escaped = false
                }
                ch == '\\' && !inSingle -> escaped = true
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (cur.isNotEmpty()) {
                        result.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }
}
