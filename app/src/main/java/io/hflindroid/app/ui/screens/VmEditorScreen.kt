package io.hflindroid.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.AppLanguage
import io.hflindroid.app.data.AudioBackend
import io.hflindroid.app.data.AudioDevice
import io.hflindroid.app.data.BootOrder
import io.hflindroid.app.data.DiskCacheMode
import io.hflindroid.app.data.DiskInterface
import io.hflindroid.app.data.DisplayScaling
import io.hflindroid.app.data.FirmwareMode
import io.hflindroid.app.data.MouseMode
import io.hflindroid.app.data.NicModel
import io.hflindroid.app.data.PointerDeviceMode
import io.hflindroid.app.data.PortForward
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.UsbController
import io.hflindroid.app.data.VgaAdapter
import io.hflindroid.app.data.VmArch
import io.hflindroid.app.data.VmConfig
import io.hflindroid.app.engine.QemuCommandBuilder
import io.hflindroid.app.engine.QemuRuntime
import io.hflindroid.app.ui.components.ChoiceChipPill
import io.hflindroid.app.ui.components.HfCard
import io.hflindroid.app.ui.components.SectionHeader
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.components.SettingToggleRow
import io.hflindroid.app.ui.theme.LocalHfPalette
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VmEditorScreen(
    initialVm: VmConfig,
    repository: StorageRepository,
    runtime: QemuRuntime,
    onBack: () -> Unit,
    onLaunch: (VmConfig) -> Unit
) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val settings by repository.settings.collectAsState()
    val profiles by repository.profiles.collectAsState()
    val isRu = settings.language == AppLanguage.RU

    var vm by remember(initialVm.id) { mutableStateOf(initialVm) }
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Boot", "CPU/RAM", "Storage", "Display", "Audio", "Network", "Input", "Expert")

    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            Toast.makeText(ctx, "Importing ISO...", Toast.LENGTH_SHORT).show()
            repository.importUriToStorage(uri, isIso = true) { _, _ -> }
                .onSuccess { path ->
                    vm = vm.copy(isoPath = path)
                    Toast.makeText(ctx, "ISO attached: ${File(path).name}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { Toast.makeText(ctx, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    val diskPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            Toast.makeText(ctx, "Importing disk...", Toast.LENGTH_SHORT).show()
            repository.importUriToStorage(uri, isIso = false) { _, _ -> }
                .onSuccess { path ->
                    vm = vm.copy(diskPath = path)
                    Toast.makeText(ctx, "Disk attached: ${File(path).name}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { Toast.makeText(ctx, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    var newDiskSizeGb by remember { mutableStateOf(20) }

    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = p.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(vm.name.ifBlank { "VM" }, color = p.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("${vm.arch.name} • ${vm.ramMb}MB • ${vm.cpuCores}c", color = p.primary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            IconButton(onClick = {
                repository.upsertVm(vm)
                Toast.makeText(ctx, if (isRu) "Сохранено" else "Saved", Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Default.Save, null, tint = p.accent)
            }
            Button(
                onClick = {
                    repository.upsertVm(vm)
                    onLaunch(vm)
                },
                colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = Color(0xFF041016)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isRu) "СТАРТ" else "BOOT", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        // Category Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEachIndexed { idx, title ->
                ChoiceChipPill(title, tabIndex == idx, onClick = { tabIndex = idx })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tabIndex) {
                0 -> item { // Boot & General
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(if (isRu) "Основное и загрузка" else "General & Boot")
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = vm.name,
                            onValueChange = { vm = vm.copy(name = it) },
                            label = { Text(if (isRu) "Название VM" else "VM Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingToggleRow(
                            title = if (isRu) "Режим Remote VNC (без локального QEMU)" else "Remote VNC-Only Mode",
                            subtitle = if (isRu) "Подключаться к ПК / Termux / Proxmox VNC" else "Connect to external PC / Termux / Proxmox VNC",
                            checked = vm.isRemoteVncOnly
                        ) { vm = vm.copy(isRemoteVncOnly = it) }

                        if (vm.isRemoteVncOnly) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = vm.remoteHost,
                                onValueChange = { vm = vm.copy(remoteHost = it) },
                                label = { Text("VNC Host / IP") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = vm.remotePort.toString(),
                                onValueChange = { vm = vm.copy(remotePort = it.toIntOrNull() ?: 5900) },
                                label = { Text("VNC Port") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = vm.remotePassword,
                                onValueChange = { vm = vm.copy(remotePassword = it) },
                                label = { Text("Password (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Spacer(Modifier.height(10.dp))
                            Text("Architecture", color = p.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                VmArch.entries.forEach { arch ->
                                    ChoiceChipPill(arch.name, vm.arch == arch, onClick = {
                                        val nextMachine = if (arch == VmArch.AARCH64) "virt" else "q35"
                                        vm = vm.copy(arch = arch, machine = nextMachine)
                                    })
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Machine Type", color = p.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("q35", "pc", "virt").forEach { m ->
                                    ChoiceChipPill(m, vm.machine == m, onClick = { vm = vm.copy(machine = m) })
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Firmware", color = p.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FirmwareMode.entries.forEach { fw ->
                                    ChoiceChipPill(if (isRu) fw.labelRu else fw.labelEn, vm.firmware == fw, onClick = { vm = vm.copy(firmware = fw) })
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Boot Order", color = p.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BootOrder.entries.forEach { bo ->
                                    ChoiceChipPill(if (isRu) bo.labelRu else bo.labelEn, vm.bootOrder == bo, onClick = { vm = vm.copy(bootOrder = bo) })
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = vm.kernelPath,
                                onValueChange = { vm = vm.copy(kernelPath = it) },
                                label = { Text("Direct Kernel path (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = vm.initrdPath,
                                onValueChange = { vm = vm.copy(initrdPath = it) },
                                label = { Text("Initrd path (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = vm.kernelCmdline,
                                onValueChange = { vm = vm.copy(kernelCmdline = it) },
                                label = { Text("Kernel cmdline (-append)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                1 -> item { // CPU & RAM
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("CPU / Acceleration / RAM")
                        Spacer(Modifier.height(10.dp))
                        Text("CPU Model", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val models = if (vm.arch == VmArch.AARCH64) listOf("cortex-a76", "cortex-a72", "max", "host")
                            else listOf("max", "qemu64", "Haswell", "Skylake-Client", "IvyBridge", "EPYC", "host")
                            models.forEach { m ->
                                ChoiceChipPill(m, vm.cpuModel == m, onClick = { vm = vm.copy(cpuModel = m) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        SettingSliderRow("CPU Cores", "${vm.cpuCores}", vm.cpuCores.toFloat(), 1f..8f, steps = 6) {
                            vm = vm.copy(cpuCores = it.roundToInt())
                        }
                        SettingSliderRow("Threads / Core", "${vm.cpuThreads}", vm.cpuThreads.toFloat(), 1f..2f, steps = 0) {
                            vm = vm.copy(cpuThreads = it.roundToInt())
                        }
                        SettingSliderRow("RAM (Memory)", "${vm.ramMb} MB", vm.ramMb.toFloat(), 256f..8192f, steps = 30) {
                            vm = vm.copy(ramMb = ((it / 256f).roundToInt() * 256).coerceAtLeast(256))
                        }
                        SettingSliderRow("TCG JIT TB Cache", "${vm.tcgTbSizeMb} MB", vm.tcgTbSizeMb.toFloat(), 64f..1024f, steps = 14) {
                            vm = vm.copy(tcgTbSizeMb = ((it / 64f).roundToInt() * 64).coerceAtLeast(64))
                        }
                        SettingToggleRow("Multi-threaded TCG (MTTCG)", "Huge speedup on multi-core ARM64 phones", vm.enableMttcg) {
                            vm = vm.copy(enableMttcg = it)
                        }
                        SettingToggleRow("Auto-use /dev/kvm if available", "Detected: ${if (runtime.isKvmAvailable()) "YES" else "NO (using TCG)"}", vm.useKvmIfAvailable) {
                            vm = vm.copy(useKvmIfAvailable = it)
                        }
                        SettingToggleRow("VirtIO Memory Balloon", null, vm.enableBalloon) {
                            vm = vm.copy(enableBalloon = it)
                        }
                    }
                }

                2 -> item { // Storage & ISO
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("CD-ROM (.ISO) & Virtual Disks")
                        Spacer(Modifier.height(10.dp))
                        Text("ISO: ${if (vm.isoPath.isBlank()) "(none)" else vm.isoPath}", color = p.primary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { isoPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Attach .ISO")
                            }
                            if (vm.isoPath.isNotBlank()) {
                                OutlinedButton(onClick = { vm = vm.copy(isoPath = "") }) { Text("Eject") }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Primary Disk: ${if (vm.diskPath.isBlank()) "(none)" else vm.diskPath}", color = p.accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { diskPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                                Text("Import Disk")
                            }
                            if (vm.diskPath.isNotBlank()) {
                                OutlinedButton(onClick = { vm = vm.copy(diskPath = "") }) { Text("Detach") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        SettingSliderRow("New QCOW2 Disk Size", "$newDiskSizeGb GB", newDiskSizeGb.toFloat(), 4f..128f) {
                            newDiskSizeGb = it.roundToInt()
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val safe = vm.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "disk" }
                                    val outFile = File(repository.diskDir, "${safe}_${System.currentTimeMillis() % 10000}.qcow2")
                                    runtime.createQcow2Disk(outFile, newDiskSizeGb, settings)
                                        .onSuccess {
                                            vm = vm.copy(diskPath = outFile.absolutePath)
                                            repository.upsertVm(vm)
                                            Toast.makeText(ctx, "Created ${outFile.name}", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(ctx, "${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = Color(0xFF041016)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Create & Attach ${newDiskSizeGb}GB QCOW2", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Disk Interface", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DiskInterface.entries.forEach { di ->
                                ChoiceChipPill(di.label, vm.diskInterface == di, onClick = { vm = vm.copy(diskInterface = di) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Disk Cache", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DiskCacheMode.entries.forEach { dc ->
                                ChoiceChipPill(dc.name, vm.diskCache == dc, onClick = { vm = vm.copy(diskCache = dc) })
                            }
                        }
                        SettingToggleRow("Enable Discard / TRIM", null, vm.enableDiscard) { vm = vm.copy(enableDiscard = it) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vm.sharedFolderPath,
                            onValueChange = { vm = vm.copy(sharedFolderPath = it) },
                            label = { Text("Shared Host Folder (VVFAT)") },
                            placeholder = { Text(repository.sharedDir.absolutePath) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SettingToggleRow("Shared Folder Writable (rw:)", "Avoid concurrent host/guest edits", vm.sharedFolderWritable) {
                            vm = vm.copy(sharedFolderWritable = it)
                        }
                    }
                }

                3 -> item { // Display
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("Display & Rendering")
                        Spacer(Modifier.height(10.dp))
                        Text("VGA / GPU Adapter", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            VgaAdapter.entries.forEach { v ->
                                ChoiceChipPill(v.name, vm.vga == v, onClick = { vm = vm.copy(vga = v) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Scaling Mode", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DisplayScaling.entries.forEach { sc ->
                                ChoiceChipPill(if (isRu) sc.labelRu else sc.labelEn, vm.displayScaling == sc, onClick = { vm = vm.copy(displayScaling = sc) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        SettingSliderRow("Target FPS Cap", "${vm.targetFps} FPS", vm.targetFps.toFloat(), 10f..60f, steps = 9) {
                            vm = vm.copy(targetFps = it.roundToInt())
                        }
                        SettingToggleRow("Nearest-Neighbor Filter", "Crisp pixelated look for retro games", vm.nearestFilter) {
                            vm = vm.copy(nearestFilter = it)
                        }
                        SettingToggleRow("Force Landscape Session", null, vm.forceLandscape) { vm = vm.copy(forceLandscape = it) }
                        SettingToggleRow("Keep Screen Awake", null, vm.keepScreenAwake) { vm = vm.copy(keepScreenAwake = it) }
                    }
                }

                4 -> item { // Audio
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("Sound Card & Audio Backend")
                        Spacer(Modifier.height(10.dp))
                        Text("Emulated Device", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AudioDevice.entries.forEach { ad ->
                                ChoiceChipPill(ad.name, vm.audioDevice == ad, onClick = { vm = vm.copy(audioDevice = ad) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Host Audio Backend", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AudioBackend.entries.forEach { ab ->
                                ChoiceChipPill(if (isRu) ab.labelRu else ab.labelEn, vm.audioBackend == ab, onClick = { vm = vm.copy(audioBackend = ab) })
                            }
                        }
                        if (vm.audioBackend == AudioBackend.PULSE_TCP) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = vm.pulseTcpServer,
                                onValueChange = { vm = vm.copy(pulseTcpServer = it) },
                                label = { Text("PulseAudio TCP Server") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                5 -> item { // Network & Ports
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("Network (SLIRP NAT) & Port Forwards")
                        Spacer(Modifier.height(8.dp))
                        SettingToggleRow("Enable Network", null, vm.networkEnabled) { vm = vm.copy(networkEnabled = it) }
                        if (vm.networkEnabled) {
                            Text("NIC Model", color = p.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NicModel.entries.forEach { nic ->
                                    ChoiceChipPill(nic.name, vm.nicModel == nic, onClick = { vm = vm.copy(nicModel = nic) })
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = vm.customDns,
                                onValueChange = { vm = vm.copy(customDns = it) },
                                label = { Text("DNS Server") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Port Forwarding Rules", color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                OutlinedButton(onClick = {
                                    vm = vm.copy(portForwards = vm.portForwards + PortForward(name = "HTTP", hostPort = 8080, guestPort = 80))
                                }) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                    Text("Add")
                                }
                            }
                            vm.portForwards.forEachIndexed { idx, pf ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = pf.hostPort.toString(),
                                        onValueChange = { v ->
                                            val list = vm.portForwards.toMutableList()
                                            list[idx] = pf.copy(hostPort = v.toIntOrNull() ?: pf.hostPort)
                                            vm = vm.copy(portForwards = list)
                                        },
                                        label = { Text("Host") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("→", color = p.primary)
                                    OutlinedTextField(
                                        value = pf.guestPort.toString(),
                                        onValueChange = { v ->
                                            val list = vm.portForwards.toMutableList()
                                            list[idx] = pf.copy(guestPort = v.toIntOrNull() ?: pf.guestPort)
                                            vm = vm.copy(portForwards = list)
                                        },
                                        label = { Text("Guest") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = {
                                        vm = vm.copy(portForwards = vm.portForwards.filterNot { it.id == pf.id })
                                    }) {
                                        Icon(Icons.Default.Delete, null, tint = p.danger)
                                    }
                                }
                            }
                        }
                    }
                }

                6 -> item { // Input
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("USB, Mouse & Default Gaming Layout")
                        Spacer(Modifier.height(10.dp))
                        Text("USB Controller", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            UsbController.entries.forEach { u ->
                                ChoiceChipPill(u.name, vm.usbController == u, onClick = { vm = vm.copy(usbController = u) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Pointer Emulation", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PointerDeviceMode.entries.forEach { pd ->
                                ChoiceChipPill(pd.label, vm.pointerDevice == pd, onClick = { vm = vm.copy(pointerDevice = pd) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Default Mouse Mode", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MouseMode.entries.forEach { mm ->
                                ChoiceChipPill(if (isRu) mm.labelRu else mm.labelEn, vm.defaultMouseMode == mm, onClick = { vm = vm.copy(defaultMouseMode = mm) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Default Keyboard / Gamepad Profile", color = p.textMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            profiles.forEach { prof ->
                                ChoiceChipPill(prof.name, vm.defaultInputProfileId == prof.id, onClick = { vm = vm.copy(defaultInputProfileId = prof.id) })
                            }
                        }
                    }
                }

                7 -> item { // Expert CLI
                    val previewCmd = remember(vm, settings) {
                        QemuCommandBuilder.formatCommandForPreview(
                            QemuCommandBuilder.buildCommand(
                                vm = vm,
                                runtime = runtime,
                                settings = settings,
                                vmDataDir = File(repository.rootDir, "vm_${vm.id}"),
                                vncPort = vm.vncDisplayPort,
                                qmpPort = vm.qmpPort
                            )
                        )
                    }
                    HfCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader("Expert QEMU Flags & CLI Preview")
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vm.extraArgs,
                            onValueChange = { vm = vm.copy(extraArgs = it) },
                            label = { Text("Extra raw QEMU arguments") },
                            placeholder = { Text("-smp 4 -cpu max,+avx2 ...") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vm.notes,
                            onValueChange = { vm = vm.copy(notes = it) },
                            label = { Text("Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Generated Command", color = p.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(previewCmd))
                                Toast.makeText(ctx, "Copied CLI!", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.ContentCopy, null, tint = p.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = previewCmd,
                            color = p.accent,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(p.bg, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}
