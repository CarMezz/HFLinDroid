package io.hflindroid.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AppThemeId(val displayNameRu: String, val displayNameEn: String) {
    CYBER_NEON("Cyber Neon", "Cyber Neon"),
    STEALTH_CARBON("Stealth Carbon", "Stealth Carbon"),
    RETRO_AMBER("Retro CRT Amber", "Retro CRT Amber"),
    MINIMAL_SLATE("Minimal Slate", "Minimal Slate")
}

@Serializable
enum class AppLanguage {
    RU, EN
}

@Serializable
enum class VmArch(val label: String, val binaryKey: String) {
    X86_64("x86_64 (PC / SteamOS / Debian / antiX)", "qemu-system-x86_64"),
    AARCH64("aarch64 (ARM64 Linux)", "qemu-system-aarch64")
}

@Serializable
enum class FirmwareMode(val labelRu: String, val labelEn: String) {
    SEABIOS("SeaBIOS (Legacy)", "SeaBIOS (Legacy)"),
    UEFI("UEFI (OVMF/EDK2)", "UEFI (OVMF/EDK2)")
}

@Serializable
enum class BootOrder(val qemuFlag: String, val labelRu: String, val labelEn: String) {
    CD_THEN_DISK("dc", "CD-ROM (ISO) → Диск", "CD-ROM (ISO) → Disk"),
    DISK_THEN_CD("cd", "Диск → CD-ROM (ISO)", "Disk → CD-ROM (ISO)"),
    CD_ONLY("d", "Только CD-ROM (ISO)", "CD-ROM (ISO) only"),
    DISK_ONLY("c", "Только диск", "Disk only"),
    MENU("dc", "С меню загрузки (Boot Menu)", "With Boot Menu")
}

@Serializable
enum class DiskInterface(val qemuIf: String, val label: String) {
    VIRTIO("virtio", "VirtIO-blk (Fastest)"),
    NVME("nvme", "NVMe"),
    SATA("ide", "SATA / AHCI"),
    IDE("ide", "IDE (Legacy)")
}

@Serializable
enum class DiskCacheMode(val qemuCache: String, val label: String) {
    WRITEBACK("writeback", "Writeback (Fast)"),
    WRITETHROUGH("writethrough", "Writethrough (Safe)"),
    UNSAFE("unsafe", "Unsafe (Max Speed)"),
    NONE("none", "None (Direct)")
}

@Serializable
enum class VgaAdapter(val qemuDevice: String, val label: String) {
    VIRTIO("virtio", "VirtIO-GPU (Modern Linux)"),
    STD("std", "Standard VGA (Bochs)"),
    VMWARE("vmware", "VMware SVGA-II"),
    QXL("qxl", "QXL (SPICE/High Res)"),
    CIRRUS("cirrus", "Cirrus Logic (Old OS)"),
    RAMFB("ramfb", "ramfb (ARM64 UEFI)")
}

@Serializable
enum class NicModel(val qemuModel: String, val label: String) {
    VIRTIO("virtio-net-pci", "VirtIO-Net (Fast)"),
    E1000("e1000", "Intel E1000 (Compatible)"),
    RTL8139("rtl8139", "Realtek RTL8139 (Legacy)")
}

@Serializable
enum class AudioDevice(val id: String, val label: String) {
    NONE("none", "Disabled"),
    AC97("ac97", "AC97 (Compatible)"),
    HDA("hda", "Intel HDA (Modern / SteamOS)"),
    ES1370("es1370", "Creative ES1370"),
    SB16("sb16", "Sound Blaster 16")
}

@Serializable
enum class AudioBackend(val labelRu: String, val labelEn: String) {
    NONE("Выкл", "Off"),
    FIFO_AUDIOTRACK("WAV FIFO → AudioTrack (Эксперим.)", "WAV FIFO → AudioTrack (Exp.)"),
    PULSE_TCP("PulseAudio TCP (Termux)", "PulseAudio TCP (Termux)")
}

@Serializable
enum class DisplayScaling(val labelRu: String, val labelEn: String) {
    FIT("По экрану (Fit)", "Fit Aspect"),
    FILL("Заполнить (Crop)", "Fill / Crop"),
    STRETCH("Растянуть", "Stretch"),
    INTEGER("Целочисленное (Pixel)", "Integer Pixel")
}

@Serializable
enum class MouseMode(val labelRu: String, val labelEn: String) {
    TRACKPAD("Трекпад (Относит.)", "Trackpad (Relative)"),
    DIRECT_TOUCH("Прямой тач", "Direct Touch"),
    SPLIT_GAMING("Гейминг (Сплит-зона)", "Gaming (Split Aim)")
}

@Serializable
enum class PointerDeviceMode(val label: String) {
    USB_TABLET("usb-tablet (Direct Touch / Desktop)"),
    PS2("PS/2 Mouse (FPS / Relative)")
}

@Serializable
enum class UsbController(val qemuDevice: String, val label: String) {
    XHCI("qemu-xhci", "USB 3.0 (xHCI)"),
    EHCI("usb-ehci", "USB 2.0 (EHCI)"),
    NONE("none", "Disabled")
}

@Serializable
data class PortForward(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "SSH",
    val protocol: String = "tcp",
    val hostPort: Int = 2222,
    val guestPort: Int = 22
)

@Serializable
data class VmConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Linux PC",
    val presetId: String = "custom",
    val badge: String = "LINUX",
    val accentHex: Long = 0xFF00E5FF,
    val arch: VmArch = VmArch.X86_64,
    val machine: String = "q35",
    val firmware: FirmwareMode = FirmwareMode.SEABIOS,
    val bootOrder: BootOrder = BootOrder.CD_THEN_DISK,
    val cpuModel: String = "max",
    val cpuCores: Int = 4,
    val cpuThreads: Int = 1,
    val enableMttcg: Boolean = true,
    val tcgTbSizeMb: Int = 256,
    val useKvmIfAvailable: Boolean = true,
    val ramMb: Int = 2048,
    val allocatedDiskGb: Int = 20,
    val enableBalloon: Boolean = true,
    val isoPath: String = "",
    val diskPath: String = "",
    val secondaryDiskPath: String = "",
    val diskInterface: DiskInterface = DiskInterface.VIRTIO,
    val diskCache: DiskCacheMode = DiskCacheMode.WRITEBACK,
    val enableDiscard: Boolean = true,
    val sharedFolderPath: String = "",
    val sharedFolderWritable: Boolean = false,
    val kernelPath: String = "",
    val initrdPath: String = "",
    val kernelCmdline: String = "",
    val vga: VgaAdapter = VgaAdapter.STD,
    val displayWidth: Int = 1280,
    val displayHeight: Int = 720,
    val targetFps: Int = 30,
    val displayScaling: DisplayScaling = DisplayScaling.FIT,
    val nearestFilter: Boolean = false,
    val audioDevice: AudioDevice = AudioDevice.AC97,
    val audioBackend: AudioBackend = AudioBackend.NONE,
    val pulseTcpServer: String = "127.0.0.1:4713",
    val networkEnabled: Boolean = true,
    val nicModel: NicModel = NicModel.VIRTIO,
    val customDns: String = "1.1.1.1",
    val portForwards: List<PortForward> = listOf(PortForward()),
    val usbController: UsbController = UsbController.XHCI,
    val pointerDevice: PointerDeviceMode = PointerDeviceMode.USB_TABLET,
    val vncDisplayPort: Int = 5901,
    val qmpPort: Int = 4444,
    val defaultInputProfileId: String = "fps_wasd",
    val defaultMouseMode: MouseMode = MouseMode.TRACKPAD,
    val forceLandscape: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val extraArgs: String = "",
    val notes: String = "",
    val isRemoteVncOnly: Boolean = false,
    val remoteHost: String = "127.0.0.1",
    val remotePort: Int = 5900,
    val remotePassword: String = "",
    val lastRunMillis: Long = 0L
)

@Serializable
enum class ControlType {
    KEY,
    COMBO,
    DPAD_WASD,
    DPAD_ARROWS,
    MOUSE_LEFT,
    MOUSE_RIGHT,
    MOUSE_MIDDLE,
    SCROLL_UP,
    SCROLL_DOWN,
    TRACKPAD_ZONE
}

@Serializable
enum class ControlShape {
    CIRCLE,
    ROUNDED_RECT,
    PILL
}

@Serializable
data class OverlayControl(
    val id: String = UUID.randomUUID().toString(),
    val type: ControlType = ControlType.KEY,
    val label: String = "E",
    /** Normalized center X (0f..1f) */
    val x: Float = 0.5f,
    /** Normalized center Y (0f..1f) */
    val y: Float = 0.5f,
    /** Normalized width relative to viewport min/width */
    val widthDp: Float = 56f,
    val heightDp: Float = 56f,
    /** Key IDs from PcKeyMap (single key or multi-key combo) */
    val keys: List<String> = listOf("e"),
    val shape: ControlShape = ControlShape.CIRCLE,
    val opacity: Float = 0.55f,
    val accentHex: Long = 0xFF00E5FF,
    val isToggle: Boolean = false,
    val haptic: Boolean = true
)

@Serializable
data class InputProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Custom Profile",
    val description: String = "",
    val builtIn: Boolean = false,
    val globalOpacity: Float = 0.65f,
    val globalScale: Float = 1.0f,
    val showMouseCluster: Boolean = true,
    val controls: List<OverlayControl> = emptyList()
)

@Serializable
data class AppSettings(
    val language: AppLanguage = AppLanguage.RU,
    val themeId: AppThemeId = AppThemeId.CYBER_NEON,
    val externalQemuBinaryDir: String = "",
    val externalFirmwareDir: String = "",
    val customStorageDir: String = "",
    val mouseSensitivity: Float = 1.35f,
    val mouseAcceleration: Boolean = true,
    val naturalScroll: Boolean = false,
    val invertMouseY: Boolean = false,
    val scrollSpeed: Float = 1.0f,
    val showVirtualCursor: Boolean = true,
    val tapToClick: Boolean = true,
    val floatingKeyboardOpacity: Float = 0.85f,
    val floatingKeyboardScale: Float = 1.0f,
    val floatingKeyboardCompact: Boolean = false,
    val hapticFeedback: Boolean = true,
    val showFpsCounter: Boolean = true,
    val runInBackgroundService: Boolean = true,
    val performanceMode: Boolean = true,
    val pinToBigCores: Boolean = true,
    val activeInputProfileId: String = "fps_wasd",
    val editorSnapGrid: Float = 0.025f
)

@Serializable
data class RuntimeMeta(
    val variant: String = "none",
    val qemuVersion: String = "not bundled",
    val binaries: Map<String, String> = emptyMap(),
    val libraryCount: Int = 0,
    val firmwareCount: Int = 0,
    val uefiCode: String = "",
    val uefiVars: String = ""
)

@Serializable
data class VirtualDiskInfo(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val isIso: Boolean
)
