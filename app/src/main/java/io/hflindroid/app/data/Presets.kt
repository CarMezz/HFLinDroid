package io.hflindroid.app.data

object Presets {
    data class DistroTemplate(
        val id: String,
        val name: String,
        val badge: String,
        val accentHex: Long,
        val recommendedDiskGb: Int,
        val descriptionRu: String,
        val descriptionEn: String,
        val configBuilder: () -> VmConfig
    )

    val distroTemplates: List<DistroTemplate> = listOf(
        DistroTemplate(
            id = "antix",
            name = "antiX Linux",
            badge = "FAST",
            accentHex = 0xFFA8FF35,
            recommendedDiskGb = 12,
            descriptionRu = "Ультралёгкий и максимально быстрый Linux для карманного ПК (идеален для TCG).",
            descriptionEn = "Ultra-light, blazingly fast Linux for pocket PC (best TCG performance)."
        ) {
            VmConfig(
                name = "antiX Linux",
                presetId = "antix",
                badge = "FAST",
                accentHex = 0xFFA8FF35,
                arch = VmArch.X86_64,
                machine = "pc",
                firmware = FirmwareMode.SEABIOS,
                cpuModel = "max",
                cpuCores = 4,
                ramMb = 1536,
                vga = VgaAdapter.STD,
                displayWidth = 1024,
                displayHeight = 600,
                audioDevice = AudioDevice.AC97,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "terminal_dev",
                notes = "Recommended: antiX-core or antiX-full x64 ISO. Super snappy on ARM64."
            )
        },
        DistroTemplate(
            id = "debian",
            name = "Debian Desktop",
            badge = "STABLE",
            accentHex = 0xFFFF2D78,
            recommendedDiskGb = 24,
            descriptionRu = "Классический Debian (XFCE / LXQt / Live). Надёжная база под софт и ретро-игры.",
            descriptionEn = "Classic Debian (XFCE / LXQt / Live). Rock-solid pocket desktop."
        ) {
            VmConfig(
                name = "Debian Linux",
                presetId = "debian",
                badge = "STABLE",
                accentHex = 0xFFFF2D78,
                arch = VmArch.X86_64,
                machine = "q35",
                firmware = FirmwareMode.SEABIOS,
                cpuModel = "max",
                cpuCores = 4,
                ramMb = 2560,
                vga = VgaAdapter.VIRTIO,
                displayWidth = 1280,
                displayHeight = 720,
                audioDevice = AudioDevice.HDA,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "rpg_strategy",
                notes = "Pick Debian Live XFCE/LXQt ISO for best responsiveness."
            )
        },
        DistroTemplate(
            id = "alpine",
            name = "Alpine Linux",
            badge = "MINI",
            accentHex = 0xFF00E5FF,
            recommendedDiskGb = 8,
            descriptionRu = "Крошечный дистрибутив (<200 MB ISO), мгновенный запуск, консоль / dev-сервер / Docker.",
            descriptionEn = "Tiny <200 MB ISO, instant boot, ideal for CLI / dev server / lightweight GUI."
        ) {
            VmConfig(
                name = "Alpine Linux",
                presetId = "alpine",
                badge = "MINI",
                accentHex = 0xFF00E5FF,
                arch = VmArch.X86_64,
                machine = "q35",
                firmware = FirmwareMode.SEABIOS,
                cpuModel = "max",
                cpuCores = 2,
                ramMb = 768,
                vga = VgaAdapter.STD,
                displayWidth = 1024,
                displayHeight = 768,
                audioDevice = AudioDevice.NONE,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "terminal_dev",
                notes = "Use alpine-virt or alpine-standard x86_64 ISO."
            )
        },
        DistroTemplate(
            id = "arch",
            name = "Arch Linux",
            badge = "ROLLING",
            accentHex = 0xFF38BDF8,
            recommendedDiskGb = 32,
            descriptionRu = "Свобода сборки с нуля, UEFI/SeaBIOS, VirtIO-стек и кастомный WM (i3/Hyprland/Openbox).",
            descriptionEn = "Build from scratch with VirtIO stack, optional UEFI, custom WM."
        ) {
            VmConfig(
                name = "Arch Linux",
                presetId = "arch",
                badge = "ROLLING",
                accentHex = 0xFF38BDF8,
                arch = VmArch.X86_64,
                machine = "q35",
                firmware = FirmwareMode.UEFI,
                cpuModel = "max",
                cpuCores = 4,
                ramMb = 3072,
                vga = VgaAdapter.VIRTIO,
                displayWidth = 1280,
                displayHeight = 720,
                audioDevice = AudioDevice.HDA,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "terminal_dev",
                notes = "Boot archlinux-x86_64.iso; toggle SeaBIOS if your image prefers legacy boot."
            )
        },
        DistroTemplate(
            id = "ubuntu",
            name = "Ubuntu / Mint",
            badge = "DESKTOP",
            accentHex = 0xFFFF8A00,
            recommendedDiskGb = 32,
            descriptionRu = "Привычный рабочий стол Ubuntu, Xubuntu, Lubuntu или Linux Mint.",
            descriptionEn = "Familiar desktop experience for Ubuntu, Xubuntu, Lubuntu, or Linux Mint."
        ) {
            VmConfig(
                name = "Ubuntu Desktop",
                presetId = "ubuntu",
                badge = "DESKTOP",
                accentHex = 0xFFFF8A00,
                arch = VmArch.X86_64,
                machine = "q35",
                firmware = FirmwareMode.SEABIOS,
                cpuModel = "max",
                cpuCores = 4,
                ramMb = 4096,
                vga = VgaAdapter.VIRTIO,
                displayWidth = 1280,
                displayHeight = 720,
                audioDevice = AudioDevice.HDA,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "rpg_strategy",
                notes = "Xubuntu / Lubuntu / Linux Mint XFCE run much faster than GNOME."
            )
        },
        DistroTemplate(
            id = "steamos",
            name = "SteamOS / HoloISO",
            badge = "GAMING",
            accentHex = 0xFFB388FF,
            recommendedDiskGb = 64,
            descriptionRu = "UEFI q35 + OVMF + 6 GB RAM + геймпад-профиль Deck. Примечание: тяжёлые 3D-образы под TCG эмуляцией x86_64→ARM64 работают медленно без KVM/GPU-passthrough.",
            descriptionEn = "UEFI q35 + OVMF + 6 GB RAM + Deck layout. Note: heavy 3D x86_64 images run slowly under software TCG without KVM/GPU passthrough."
        ) {
            VmConfig(
                name = "SteamOS / HoloISO",
                presetId = "steamos",
                badge = "GAMING",
                accentHex = 0xFFB388FF,
                arch = VmArch.X86_64,
                machine = "q35",
                firmware = FirmwareMode.UEFI,
                cpuModel = "max",
                cpuCores = 6,
                tcgTbSizeMb = 512,
                ramMb = 6144,
                vga = VgaAdapter.VIRTIO,
                displayWidth = 1280,
                displayHeight = 800,
                audioDevice = AudioDevice.HDA,
                diskInterface = DiskInterface.NVME,
                nicModel = NicModel.VIRTIO,
                usbController = UsbController.XHCI,
                pointerDevice = PointerDeviceMode.PS2,
                defaultInputProfileId = "steamos_deck",
                defaultMouseMode = MouseMode.SPLIT_GAMING,
                notes = "Requires UEFI (edk2/OVMF bundled in CI build). Heavy games work best via Remote VNC/Moonlight or lightweight native indie titles."
            )
        },
        DistroTemplate(
            id = "arm64_linux",
            name = "ARM64 Linux (virt)",
            badge = "ARM64",
            accentHex = 0xFF00FFA3,
            recommendedDiskGb = 20,
            descriptionRu = "Нативная архитектура aarch64 (требует full-сборку APK). Быстрее при наличии KVM.",
            descriptionEn = "Native aarch64 guest (requires full APK variant). Fast when KVM is supported."
        ) {
            VmConfig(
                name = "ARM64 Linux",
                presetId = "arm64_linux",
                badge = "ARM64",
                accentHex = 0xFF00FFA3,
                arch = VmArch.AARCH64,
                machine = "virt",
                firmware = FirmwareMode.UEFI,
                cpuModel = "cortex-a76",
                cpuCores = 4,
                ramMb = 3072,
                vga = VgaAdapter.RAMFB,
                displayWidth = 1280,
                displayHeight = 720,
                audioDevice = AudioDevice.HDA,
                diskInterface = DiskInterface.VIRTIO,
                nicModel = NicModel.VIRTIO,
                defaultInputProfileId = "fps_wasd",
                notes = "Use an ARM64 Debian/Alpine/Ubuntu ISO with the 'full' APK build."
            )
        },
        DistroTemplate(
            id = "remote_vnc",
            name = "Remote PC / Termux VNC",
            badge = "VNC",
            accentHex = 0xFF22D3EE,
            recommendedDiskGb = 0,
            descriptionRu = "Подключение к внешнему VNC-серверу (Termux QEMU, домашний ПК, SteamOS, Proxmox) с нашим гейминг-оверлеем!",
            descriptionEn = "Connect to an external VNC server (Termux QEMU, PC, SteamOS, Proxmox) with our gaming overlays!"
        ) {
            VmConfig(
                name = "Remote Linux VNC",
                presetId = "remote_vnc",
                badge = "VNC",
                accentHex = 0xFF22D3EE,
                isRemoteVncOnly = true,
                remoteHost = "127.0.0.1",
                remotePort = 5900,
                defaultInputProfileId = "fps_wasd",
                defaultMouseMode = MouseMode.SPLIT_GAMING,
                notes = "Works even with the tiny Lite APK variant!"
            )
        }
    )

    fun detectTemplate(fileName: String): DistroTemplate {
        val lower = fileName.lowercase()
        val id = when {
            lower.contains("antix") -> "antix"
            lower.contains("debian") -> "debian"
            lower.contains("alpine") -> "alpine"
            lower.contains("arch") -> "arch"
            lower.contains("ubuntu") || lower.contains("mint") -> "ubuntu"
            lower.contains("steam") || lower.contains("holo") || lower.contains("bazzite") -> "steamos"
            lower.contains("arm64") || lower.contains("aarch64") -> "arm64_linux"
            else -> "debian"
        }
        return distroTemplates.first { it.id == id }
    }

    val builtInInputProfiles: List<InputProfile> = listOf(
        InputProfile(
            id = "fps_wasd",
            name = "FPS / Action (WASD)",
            description = "8-way WASD + Sprint/Crouch toggles + Space/E/R/F/Q + LMB/RMB",
            builtIn = true,
            globalOpacity = 0.62f,
            globalScale = 1.0f,
            showMouseCluster = true,
            controls = listOf(
                OverlayControl("fps_dpad", ControlType.DPAD_WASD, "WASD", 0.14f, 0.68f, 138f, 138f, listOf("w", "a", "s", "d"), ControlShape.CIRCLE, 0.6f, 0xFF00E5FF),
                OverlayControl("fps_shift", ControlType.KEY, "SHIFT", 0.08f, 0.36f, 64f, 44f, listOf("shift_l"), ControlShape.PILL, 0.55f, 0xFFA8FF35, isToggle = true),
                OverlayControl("fps_ctrl", ControlType.KEY, "CTRL", 0.18f, 0.36f, 60f, 44f, listOf("ctrl_l"), ControlShape.PILL, 0.55f, 0xFFFFB74D, isToggle = true),
                OverlayControl("fps_esc", ControlType.KEY, "ESC", 0.06f, 0.16f, 52f, 36f, listOf("esc"), ControlShape.PILL, 0.5f, 0xFFFF2D78),
                OverlayControl("fps_tab", ControlType.KEY, "TAB", 0.14f, 0.16f, 52f, 36f, listOf("tab"), ControlShape.PILL, 0.5f, 0xFF00E5FF),
                OverlayControl("fps_1", ControlType.KEY, "1", 0.38f, 0.90f, 44f, 42f, listOf("1"), ControlShape.ROUNDED_RECT, 0.45f, 0xFFCBD5E1),
                OverlayControl("fps_2", ControlType.KEY, "2", 0.45f, 0.90f, 44f, 42f, listOf("2"), ControlShape.ROUNDED_RECT, 0.45f, 0xFFCBD5E1),
                OverlayControl("fps_3", ControlType.KEY, "3", 0.52f, 0.90f, 44f, 42f, listOf("3"), ControlShape.ROUNDED_RECT, 0.45f, 0xFFCBD5E1),
                OverlayControl("fps_lmb", ControlType.MOUSE_LEFT, "FIRE", 0.86f, 0.62f, 74f, 74f, emptyList(), ControlShape.CIRCLE, 0.65f, 0xFFFF2D78),
                OverlayControl("fps_rmb", ControlType.MOUSE_RIGHT, "AIM", 0.76f, 0.48f, 58f, 58f, emptyList(), ControlShape.CIRCLE, 0.58f, 0xFFB388FF, isToggle = true),
                OverlayControl("fps_space", ControlType.KEY, "JMP", 0.90f, 0.84f, 64f, 50f, listOf("space"), ControlShape.PILL, 0.6f, 0xFFA8FF35),
                OverlayControl("fps_e", ControlType.KEY, "E", 0.77f, 0.74f, 52f, 52f, listOf("e"), ControlShape.CIRCLE, 0.55f, 0xFF00E5FF),
                OverlayControl("fps_r", ControlType.KEY, "R", 0.89f, 0.40f, 50f, 50f, listOf("r"), ControlShape.CIRCLE, 0.55f, 0xFF38BDF8),
                OverlayControl("fps_f", ControlType.KEY, "F", 0.68f, 0.66f, 48f, 48f, listOf("f"), ControlShape.CIRCLE, 0.52f, 0xFF00E5FF),
                OverlayControl("fps_q", ControlType.KEY, "Q", 0.92f, 0.22f, 46f, 46f, listOf("q"), ControlShape.CIRCLE, 0.50f, 0xFFFFB74D)
            )
        ),
        InputProfile(
            id = "platformer",
            name = "Platformer / Indie",
            description = "Arrows D-Pad + Z/X/C/A/S + Jump/Enter/Esc",
            builtIn = true,
            globalOpacity = 0.65f,
            globalScale = 1.0f,
            showMouseCluster = false,
            controls = listOf(
                OverlayControl("pl_dpad", ControlType.DPAD_ARROWS, "ARROWS", 0.15f, 0.68f, 144f, 144f, listOf("up", "left", "down", "right"), ControlShape.CIRCLE, 0.62f, 0xFF00E5FF),
                OverlayControl("pl_esc", ControlType.KEY, "ESC", 0.07f, 0.16f, 54f, 36f, listOf("esc"), ControlShape.PILL, 0.52f, 0xFFFF2D78),
                OverlayControl("pl_ent", ControlType.KEY, "ENTER", 0.92f, 0.16f, 68f, 36f, listOf("enter"), ControlShape.PILL, 0.52f, 0xFFA8FF35),
                OverlayControl("pl_z", ControlType.KEY, "Z", 0.78f, 0.76f, 62f, 62f, listOf("z"), ControlShape.CIRCLE, 0.65f, 0xFFA8FF35),
                OverlayControl("pl_x", ControlType.KEY, "X", 0.89f, 0.62f, 62f, 62f, listOf("x"), ControlShape.CIRCLE, 0.65f, 0xFFFF2D78),
                OverlayControl("pl_c", ControlType.KEY, "C", 0.77f, 0.52f, 54f, 54f, listOf("c"), ControlShape.CIRCLE, 0.58f, 0xFF00E5FF),
                OverlayControl("pl_space", ControlType.KEY, "SPACE", 0.88f, 0.84f, 76f, 44f, listOf("space"), ControlShape.PILL, 0.58f, 0xFF38BDF8),
                OverlayControl("pl_shift", ControlType.KEY, "SHIFT", 0.15f, 0.34f, 68f, 42f, listOf("shift_l"), ControlShape.PILL, 0.54f, 0xFFFFB74D)
            )
        ),
        InputProfile(
            id = "rpg_strategy",
            name = "RPG / Desktop / Strategy",
            description = "WASD + Hotbar 1-5 + Inventory/Map + LMB/RMB + Scroll",
            builtIn = true,
            globalOpacity = 0.55f,
            globalScale = 0.95f,
            showMouseCluster = true,
            controls = listOf(
                OverlayControl("rpg_dpad", ControlType.DPAD_WASD, "WASD", 0.13f, 0.70f, 126f, 126f, listOf("w", "a", "s", "d"), ControlShape.CIRCLE, 0.52f, 0xFF00E5FF),
                OverlayControl("rpg_1", ControlType.KEY, "1", 0.33f, 0.90f, 44f, 42f, listOf("1"), ControlShape.ROUNDED_RECT, 0.48f, 0xFFCBD5E1),
                OverlayControl("rpg_2", ControlType.KEY, "2", 0.40f, 0.90f, 44f, 42f, listOf("2"), ControlShape.ROUNDED_RECT, 0.48f, 0xFFCBD5E1),
                OverlayControl("rpg_3", ControlType.KEY, "3", 0.47f, 0.90f, 44f, 42f, listOf("3"), ControlShape.ROUNDED_RECT, 0.48f, 0xFFCBD5E1),
                OverlayControl("rpg_4", ControlType.KEY, "4", 0.54f, 0.90f, 44f, 42f, listOf("4"), ControlShape.ROUNDED_RECT, 0.48f, 0xFFCBD5E1),
                OverlayControl("rpg_5", ControlType.KEY, "5", 0.61f, 0.90f, 44f, 42f, listOf("5"), ControlShape.ROUNDED_RECT, 0.48f, 0xFFCBD5E1),
                OverlayControl("rpg_i", ControlType.KEY, "I", 0.80f, 0.34f, 46f, 46f, listOf("i"), ControlShape.CIRCLE, 0.50f, 0xFFFFB74D),
                OverlayControl("rpg_m", ControlType.KEY, "M", 0.89f, 0.34f, 46f, 46f, listOf("m"), ControlShape.CIRCLE, 0.50f, 0xFF38BDF8),
                OverlayControl("rpg_e", ControlType.KEY, "E", 0.78f, 0.56f, 52f, 52f, listOf("e"), ControlShape.CIRCLE, 0.55f, 0xFF00E5FF),
                OverlayControl("rpg_sp", ControlType.KEY, "SPACE", 0.82f, 0.86f, 76f, 44f, listOf("space"), ControlShape.PILL, 0.55f, 0xFFA8FF35),
                OverlayControl("rpg_lmb", ControlType.MOUSE_LEFT, "LMB", 0.89f, 0.60f, 62f, 56f, emptyList(), ControlShape.ROUNDED_RECT, 0.58f, 0xFF00E5FF),
                OverlayControl("rpg_rmb", ControlType.MOUSE_RIGHT, "RMB", 0.89f, 0.75f, 62f, 50f, emptyList(), ControlShape.ROUNDED_RECT, 0.58f, 0xFFFF2D78),
                OverlayControl("rpg_su", ControlType.SCROLL_UP, "▲", 0.95f, 0.58f, 38f, 42f, emptyList(), ControlShape.ROUNDED_RECT, 0.48f, 0xFF94A3B8),
                OverlayControl("rpg_sd", ControlType.SCROLL_DOWN, "▼", 0.95f, 0.74f, 38f, 42f, emptyList(), ControlShape.ROUNDED_RECT, 0.48f, 0xFF94A3B8)
            )
        ),
        InputProfile(
            id = "terminal_dev",
            name = "Terminal / SysAdmin",
            description = "Ctrl/Alt/Tab/Esc + Arrows + Ctrl+C/D/Z/L + / - | ~",
            builtIn = true,
            globalOpacity = 0.72f,
            globalScale = 1.0f,
            showMouseCluster = false,
            controls = listOf(
                OverlayControl("tm_esc", ControlType.KEY, "ESC", 0.06f, 0.70f, 52f, 42f, listOf("esc"), ControlShape.ROUNDED_RECT, 0.68f, 0xFFFF2D78),
                OverlayControl("tm_tab", ControlType.KEY, "TAB", 0.14f, 0.70f, 54f, 42f, listOf("tab"), ControlShape.ROUNDED_RECT, 0.68f, 0xFF00E5FF),
                OverlayControl("tm_ctrl", ControlType.KEY, "CTRL", 0.06f, 0.84f, 56f, 42f, listOf("ctrl_l"), ControlShape.ROUNDED_RECT, 0.72f, 0xFFA8FF35, isToggle = true),
                OverlayControl("tm_alt", ControlType.KEY, "ALT", 0.14f, 0.84f, 52f, 42f, listOf("alt_l"), ControlShape.ROUNDED_RECT, 0.72f, 0xFFFFB74D, isToggle = true),
                OverlayControl("tm_cc", ControlType.COMBO, "^C", 0.25f, 0.84f, 48f, 42f, listOf("ctrl_l", "c"), ControlShape.ROUNDED_RECT, 0.68f, 0xFFFF2D78),
                OverlayControl("tm_cd", ControlType.COMBO, "^D", 0.32f, 0.84f, 48f, 42f, listOf("ctrl_l", "d"), ControlShape.ROUNDED_RECT, 0.68f, 0xFFFF8A00),
                OverlayControl("tm_cz", ControlType.COMBO, "^Z", 0.39f, 0.84f, 48f, 42f, listOf("ctrl_l", "z"), ControlShape.ROUNDED_RECT, 0.68f, 0xFFB388FF),
                OverlayControl("tm_cl", ControlType.COMBO, "^L", 0.46f, 0.84f, 48f, 42f, listOf("ctrl_l", "l"), ControlShape.ROUNDED_RECT, 0.68f, 0xFF00E5FF),
                OverlayControl("tm_sl", ControlType.KEY, "/", 0.56f, 0.84f, 42f, 42f, listOf("slash"), ControlShape.ROUNDED_RECT, 0.65f, 0xFFCBD5E1),
                OverlayControl("tm_mn", ControlType.KEY, "-", 0.62f, 0.84f, 42f, 42f, listOf("minus"), ControlShape.ROUNDED_RECT, 0.65f, 0xFFCBD5E1),
                OverlayControl("tm_pp", ControlType.KEY, "|", 0.68f, 0.84f, 42f, 42f, listOf("pipe"), ControlShape.ROUNDED_RECT, 0.65f, 0xFFCBD5E1),
                OverlayControl("tm_tl", ControlType.KEY, "~", 0.74f, 0.84f, 42f, 42f, listOf("tilde"), ControlShape.ROUNDED_RECT, 0.65f, 0xFFCBD5E1),
                OverlayControl("tm_dpad", ControlType.DPAD_ARROWS, "ARROWS", 0.88f, 0.72f, 118f, 118f, listOf("up", "left", "down", "right"), ControlShape.CIRCLE, 0.65f, 0xFF00E5FF)
            )
        ),
        InputProfile(
            id = "steamos_deck",
            name = "SteamOS / Deck",
            description = "Handheld console layout: D-Pad + ABXY + L1/R1/L2/R2 + Super/Start/Select",
            builtIn = true,
            globalOpacity = 0.66f,
            globalScale = 1.0f,
            showMouseCluster = true,
            controls = listOf(
                OverlayControl("dk_l2", ControlType.KEY, "L2", 0.08f, 0.22f, 70f, 38f, listOf("ctrl_l"), ControlShape.PILL, 0.60f, 0xFF94A3B8),
                OverlayControl("dk_l1", ControlType.KEY, "L1", 0.08f, 0.36f, 68f, 36f, listOf("q"), ControlShape.PILL, 0.60f, 0xFF38BDF8),
                OverlayControl("dk_r2", ControlType.KEY, "R2", 0.92f, 0.22f, 70f, 38f, listOf("shift_l"), ControlShape.PILL, 0.60f, 0xFF94A3B8),
                OverlayControl("dk_r1", ControlType.KEY, "R1", 0.92f, 0.36f, 68f, 36f, listOf("f"), ControlShape.PILL, 0.60f, 0xFF38BDF8),
                OverlayControl("dk_dpad", ControlType.DPAD_ARROWS, "D-PAD", 0.14f, 0.68f, 138f, 138f, listOf("up", "left", "down", "right"), ControlShape.CIRCLE, 0.62f, 0xFF00E5FF),
                OverlayControl("dk_sel", ControlType.KEY, "VIEW", 0.38f, 0.88f, 58f, 32f, listOf("tab"), ControlShape.PILL, 0.52f, 0xFFCBD5E1),
                OverlayControl("dk_gui", ControlType.KEY, "STEAM", 0.50f, 0.88f, 66f, 34f, listOf("super_l"), ControlShape.PILL, 0.60f, 0xFFB388FF),
                OverlayControl("dk_str", ControlType.KEY, "MENU", 0.62f, 0.88f, 58f, 32f, listOf("esc"), ControlShape.PILL, 0.52f, 0xFFCBD5E1),
                OverlayControl("dk_y", ControlType.KEY, "Y", 0.84f, 0.54f, 54f, 54f, listOf("r"), ControlShape.CIRCLE, 0.65f, 0xFFFFB74D),
                OverlayControl("dk_x", ControlType.KEY, "X", 0.76f, 0.66f, 54f, 54f, listOf("e"), ControlShape.CIRCLE, 0.65f, 0xFF38BDF8),
                OverlayControl("dk_b", ControlType.KEY, "B", 0.92f, 0.66f, 54f, 54f, listOf("esc"), ControlShape.CIRCLE, 0.65f, 0xFFFF2D78),
                OverlayControl("dk_a", ControlType.KEY, "A", 0.84f, 0.78f, 56f, 56f, listOf("enter"), ControlShape.CIRCLE, 0.65f, 0xFFA8FF35)
            )
        )
    )
}
