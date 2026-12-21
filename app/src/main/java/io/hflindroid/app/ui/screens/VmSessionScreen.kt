package io.hflindroid.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.hflindroid.app.data.MouseMode
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.VmConfig
import io.hflindroid.app.engine.VmRunState
import io.hflindroid.app.engine.VmSessionManager
import io.hflindroid.app.ui.components.ChoiceChipPill
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.components.SettingToggleRow
import io.hflindroid.app.ui.components.VmDisplaySurface
import io.hflindroid.app.ui.overlay.FloatingKeyboard
import io.hflindroid.app.ui.overlay.LayoutEditorOverlay
import io.hflindroid.app.ui.overlay.OverlayInputLayer
import io.hflindroid.app.ui.theme.LocalHfPalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VmSessionScreen(
    vm: VmConfig,
    repository: StorageRepository,
    session: VmSessionManager,
    onExit: () -> Unit
) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val scope = rememberCoroutineScope()

    val settings by repository.settings.collectAsState()
    val profiles by repository.profiles.collectAsState()
    val runState by session.state.collectAsState()
    val errorMsg by session.errorMessage.collectAsState()
    val fps by session.rfb.fps.collectAsState()
    val desktopSize by session.rfb.desktopSize.collectAsState()
    val logs by session.logs.collectAsState()
    val monitorOut by session.monitorOutput.collectAsState()

    var showGamingOverlay by remember { mutableStateOf(true) }
    var showFloatingKeyboard by remember { mutableStateOf(false) }
    var showLayoutEditor by remember { mutableStateOf(false) }
    var showDrawer by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableIntStateOf(0) } // 0=Control, 1=Input, 2=Monitor, 3=Logs
    var mouseMode by remember(vm.id) { mutableStateOf(vm.defaultMouseMode) }
    var activeProfileId by remember(vm.id) { mutableStateOf(vm.defaultInputProfileId) }
    var liveOpacity by remember { mutableStateOf(-1f) }
    var liveScale by remember { mutableStateOf(-1f) }
    var monitorInput by remember { mutableStateOf("") }
    var snapshotTag by remember { mutableStateOf("quick") }

    val baseProfile = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()
    val effectiveProfile = baseProfile.copy(
        globalOpacity = if (liveOpacity > 0f) liveOpacity else baseProfile.globalOpacity,
        globalScale = if (liveScale > 0f) liveScale else baseProfile.globalScale
    )

    val hotIsoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            repository.importUriToStorage(uri, isIso = true) { _, _ -> }
                .onSuccess { path -> session.swapIso(path) }
        }
    }

    // Immersive fullscreen + optional landscape lock + keep screen awake + sustained boost
    DisposableEffect(vm.forceLandscape, vm.keepScreenAwake, settings.performanceMode) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (vm.forceLandscape) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        val window = activity?.window
        if (window != null) {
            if (vm.keepScreenAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        session.performanceTuner.applySessionWindowBoost(activity, settings.performanceMode)
        onDispose {
            session.performanceTuner.applySessionWindowBoost(activity, false)
            activity?.requestedOrientation = prevOrientation
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Live VM Display Surface
        VmDisplaySurface(
            session = session,
            settings = settings,
            mouseMode = mouseMode,
            scaling = vm.displayScaling,
            nearestFilter = vm.nearestFilter,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Semi-Transparent Multi-Touch Gaming Overlay
        if (showGamingOverlay && !showLayoutEditor) {
            OverlayInputLayer(
                profile = effectiveProfile,
                session = session,
                globalHaptics = settings.hapticFeedback,
                mouseSensitivity = settings.mouseSensitivity,
                invertY = settings.invertMouseY,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 3. Draggable Popup PC Keyboard
        if (showFloatingKeyboard && !showLayoutEditor) {
            FloatingKeyboard(
                session = session,
                initialOpacity = settings.floatingKeyboardOpacity,
                initialScale = settings.floatingKeyboardScale,
                initialCompact = settings.floatingKeyboardCompact,
                onDismiss = { showFloatingKeyboard = false },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
            )
        }

        // 4. Compact Top Floating Control Pill
        if (!showLayoutEditor) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp),
                shape = RoundedCornerShape(999.dp),
                color = p.surface.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, p.border.copy(alpha = 0.8f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (settings.showFpsCounter) {
                        Text(
                            "${fps}fps ${desktopSize.first}x${desktopSize.second}",
                            color = p.accent,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                    IconButton(onClick = { showGamingOverlay = !showGamingOverlay }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Gamepad, "Gaming HUD", tint = if (showGamingOverlay) p.primary else p.textMuted, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { showFloatingKeyboard = !showFloatingKeyboard }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Keyboard, "Popup Keyboard", tint = if (showFloatingKeyboard) p.primary else p.textMuted, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            val next = (MouseMode.entries.indexOf(mouseMode) + 1) % MouseMode.entries.size
                            mouseMode = MouseMode.entries[next]
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Mouse, "Mouse mode", tint = p.secondary, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { showLayoutEditor = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, "Layout Editor", tint = p.accent, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { showDrawer = !showDrawer }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Menu, "Session Menu", tint = p.textPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 5. Booting / Error Status Overlay
        if (runState == VmRunState.STARTING) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA07090E)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = p.primary)
                    Spacer(Modifier.height(12.dp))
                    Text("Booting ${vm.name}...", color = p.textPrimary, fontWeight = FontWeight.Bold)
                    Text(if (vm.isRemoteVncOnly) "${vm.remoteHost}:${vm.remotePort}" else "Initializing QEMU + RFB + QMP...", color = p.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        if (runState == VmRunState.ERROR && errorMsg != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC07090E)).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.surface,
                    border = BorderStroke(1.2.dp, p.danger)
                ) {
                    Column(modifier = Modifier.padding(18.dp).width(460.dp)) {
                        Text("VM Launch Error", color = p.danger, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(errorMsg ?: "", color = p.textPrimary, fontSize = 13.sp)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { showDrawer = true; drawerTab = 3 }, colors = ButtonDefaults.buttonColors(containerColor = p.cardElevated)) {
                                Text("View Logs", color = p.textPrimary)
                            }
                            Button(onClick = onExit, colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = Color(0xFF041016))) {
                                Text("Back to Library", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 6. Slide-Over Session Drawer
        AnimatedVisibility(
            visible = showDrawer && !showLayoutEditor,
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                modifier = Modifier.fillMaxHeight().width(330.dp),
                color = p.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, p.border)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(vm.name, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("State: ${runState.name} • ${mouseMode.name}", color = p.primary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                        IconButton(onClick = { showDrawer = false }) {
                            Icon(Icons.Default.Close, null, tint = p.textPrimary)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Power", "Input", "Monitor", "Logs").forEachIndexed { idx, lbl ->
                            ChoiceChipPill(lbl, drawerTab == idx, onClick = { drawerTab = idx })
                        }
                    }

                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        when (drawerTab) {
                            0 -> { // Power, ISO Swap, Snapshots
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = { session.togglePause() }, colors = ButtonDefaults.buttonColors(containerColor = p.warning, contentColor = Color.Black)) {
                                        Icon(if (runState == VmRunState.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (runState == VmRunState.PAUSED) "Resume" else "Pause", fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = { session.sendCtrlAltDel() }) { Text("Ctrl+Alt+Del", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { session.resetVm() }) {
                                        Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(15.dp))
                                        Text("Reset", fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { session.sendAcpiPowerDown() }) {
                                        Icon(Icons.Default.PowerSettingsNew, null, modifier = Modifier.size(15.dp))
                                        Text("ACPI Off", fontSize = 11.sp)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text("Hot-Swap CD-ROM (.ISO)", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { hotIsoPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text("Swap ISO", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { session.swapIso("") }) { Text("Eject", fontSize = 11.sp) }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text("Snapshots (savevm / loadvm)", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = snapshotTag,
                                    onValueChange = { snapshotTag = it },
                                    label = { Text("Tag") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(onClick = { session.runMonitorCommand("savevm $snapshotTag"); drawerTab = 2 }, modifier = Modifier.weight(1f)) { Text("Save", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { session.runMonitorCommand("loadvm $snapshotTag"); drawerTab = 2 }, modifier = Modifier.weight(1f)) { Text("Load", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { session.runMonitorCommand("info snapshots"); drawerTab = 2 }) { Text("List", fontSize = 11.sp) }
                                }
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        session.stopVm()
                                        onExit()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = p.danger),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Stop, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop VM & Exit", fontWeight = FontWeight.Bold)
                                }
                            }

                            1 -> { // Live Input Controls
                                Text("Mouse Mode", color = p.textMuted, fontSize = 12.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MouseMode.entries.forEach { mm ->
                                        ChoiceChipPill(mm.name, mouseMode == mm, onClick = { mouseMode = mm })
                                    }
                                }
                                SettingSliderRow("Mouse Sensitivity", "${String.format("%.2f", settings.mouseSensitivity)}x", settings.mouseSensitivity, 0.2f..4.0f) {
                                    repository.saveSettings(settings.copy(mouseSensitivity = it))
                                }
                                SettingToggleRow("Invert Y Axis", null, settings.invertMouseY) {
                                    repository.saveSettings(settings.copy(invertMouseY = it))
                                }
                                SettingToggleRow("Natural Scroll", null, settings.naturalScroll) {
                                    repository.saveSettings(settings.copy(naturalScroll = it))
                                }
                                SettingToggleRow("Virtual Cursor", null, settings.showVirtualCursor) {
                                    repository.saveSettings(settings.copy(showVirtualCursor = it))
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Gaming Overlay Profile", color = p.textMuted, fontSize = 12.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    profiles.forEach { prof ->
                                        ChoiceChipPill(prof.name, activeProfileId == prof.id, onClick = {
                                            activeProfileId = prof.id
                                            liveOpacity = -1f
                                            liveScale = -1f
                                        })
                                    }
                                }
                                SettingSliderRow("HUD Opacity", "${(effectiveProfile.globalOpacity * 100).toInt()}%", effectiveProfile.globalOpacity, 0.1f..1f) {
                                    liveOpacity = it
                                }
                                SettingSliderRow("HUD Scale", "${String.format("%.2f", effectiveProfile.globalScale)}x", effectiveProfile.globalScale, 0.6f..1.5f) {
                                    liveScale = it
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { showDrawer = false; showLayoutEditor = true }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Customize Layout Live")
                                }
                            }

                            2 -> { // QEMU HMP Monitor
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = monitorInput,
                                        onValueChange = { monitorInput = it },
                                        label = { Text("HMP command") },
                                        placeholder = { Text("info status") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = {
                                        session.runMonitorCommand(monitorInput)
                                        monitorInput = ""
                                    }) {
                                        Icon(Icons.Default.Send, null, tint = p.primary)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf("info status", "info kvm", "info block", "info network").forEach { quick ->
                                        Text(
                                            quick,
                                            color = p.primary,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(p.cardElevated)
                                                .clickable { session.runMonitorCommand(quick) }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    monitorOut.joinToString("\n").ifBlank { "(QEMU monitor ready)" },
                                    color = p.accent,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            3 -> { // Logs
                                Text(
                                    logs.joinToString("\n").ifBlank { "(No logs yet)" },
                                    color = p.textMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Live Drag-and-Drop Layout Editor
        if (showLayoutEditor) {
            LayoutEditorOverlay(
                initialProfile = effectiveProfile,
                initialSnapGrid = settings.editorSnapGrid,
                onSave = { updated ->
                    val saved = repository.saveProfile(updated)
                    activeProfileId = saved.id
                    liveOpacity = -1f
                    liveScale = -1f
                    showLayoutEditor = false
                },
                onCancel = { showLayoutEditor = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
