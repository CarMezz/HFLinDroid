package io.hflindroid.app.ui.screens

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.BuildConfig
import io.hflindroid.app.data.AppLanguage
import io.hflindroid.app.data.BootOrder
import io.hflindroid.app.data.Presets
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.Strings
import io.hflindroid.app.data.VmConfig
import io.hflindroid.app.engine.QemuRuntime
import io.hflindroid.app.ui.components.ChoiceChipPill
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.theme.LocalHfPalette
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    repository: StorageRepository,
    runtime: QemuRuntime,
    onLaunchVm: (VmConfig) -> Unit,
    onOpenProEditor: (VmConfig) -> Unit,
    onOpenLayouts: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val scope = rememberCoroutineScope()

    val vms by repository.vms.collectAsState()
    val settings by repository.settings.collectAsState()
    val s = Strings.of(settings.language)
    val isRu = settings.language == AppLanguage.RU

    val hasQemu = remember(settings.externalQemuBinaryDir) { runtime.hasBundledQemu(settings) }
    val hasKvm = remember { runtime.isKvmAvailable() }
    val allFilesAccess by repository.allFilesAccess.collectAsState()

    // Anything the user drops into the ISO folder shows up in the library automatically
    androidx.compose.runtime.LaunchedEffect(allFilesAccess, settings.customStorageDir) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.syncLibraryWithIsoFolder()
        }
    }

    // 0 = Recent, 1 = OS Library, 2 = Distros
    var activeTab by remember { mutableIntStateOf(if (vms.isNotEmpty()) 1 else 1) }
    var isGridView by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf(0f) }
    var importName by remember { mutableStateOf("") }
    var memoryDialogVm by remember { mutableStateOf<VmConfig?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        importProgress = 0f
        importName = repository.resolveDisplayName(uri)
        scope.launch {
            val res = repository.importUriToStorage(uri, isIso = true) { copied, total ->
                importProgress = if (total > 0) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            }
            res.onSuccess { isoPath ->
                val newVm = repository.addIsoToLibrary(isoPath)
                activeTab = 1
                Toast.makeText(
                    ctx,
                    if (isRu) "Добавлено: ${newVm.name}" else "Added: ${newVm.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                Toast.makeText(ctx, "Error: ${err.message}", Toast.LENGTH_LONG).show()
            }
            importing = false
        }
    }

    val recentVms = remember(vms) { vms.filter { it.lastRunMillis > 0L }.sortedByDescending { it.lastRunMillis } }

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle Animated Console Backdrop (original HFLinDroid Linux geometric pattern)
        ConsoleBackdrop(
            bgTop = p.bg,
            bgBottom = p.surface.copy(alpha = 0.96f),
            tint = p.primary
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // LEFT MAIN PANE: Tabs + View Toolbar + OS Grid/List
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                // Top Tabs flush on crisp horizontal rule (clean console launcher style)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.Bottom
                ) {
                    val tabs = listOf(
                        0 to s.tabRecent,
                        1 to s.tabLibrary,
                        2 to s.tabDistros
                    )
                    tabs.forEach { (idx, label) ->
                        val selected = activeTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                .background(
                                    if (selected) p.primary.copy(alpha = 0.9f)
                                    else p.card.copy(alpha = 0.72f)
                                )
                                .clickable { activeTab = idx }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color(0xFF041016) else p.textPrimary.copy(alpha = 0.9f),
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(3.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(p.primary.copy(alpha = 0.85f))
                )

                Spacer(Modifier.height(10.dp))

                // View Mode Toggle (Grid / List) + Settings Gear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.card.copy(alpha = 0.75f))
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 36.dp)
                                .background(if (isGridView) p.primary.copy(alpha = 0.85f) else Color.Transparent)
                                .clickable { isGridView = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.GridView,
                                contentDescription = "Grid",
                                tint = if (isGridView) Color(0xFF041016) else p.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 36.dp)
                                .background(if (!isGridView) p.primary.copy(alpha = 0.85f) else Color.Transparent)
                                .clickable { isGridView = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ViewList,
                                contentDescription = "List",
                                tint = if (!isGridView) Color(0xFF041016) else p.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.card.copy(alpha = 0.75f))
                            .clickable { onOpenSettings() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = s.navSettings, tint = p.textPrimary, modifier = Modifier.size(20.dp))
                    }

                    Spacer(Modifier.weight(1f))

                    if (importing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "${(importProgress * 100).toInt()}% $importName",
                                color = p.primary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(140.dp)
                            )
                            LinearProgressIndicator(
                                progress = { importProgress },
                                modifier = Modifier.width(90.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = p.primary,
                                trackColor = p.card
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background((if (hasQemu) p.accent else p.warning).copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = when {
                                    hasQemu && hasKvm -> "QEMU • KVM"
                                    hasQemu -> "QEMU • MTTCG"
                                    else -> "LITE / VNC"
                                },
                                color = if (hasQemu) p.accent else p.warning,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (!allFilesAccess) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = p.warning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, p.warning.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                if (isRu) "Дай доступ к файлам — тогда образы и диски будут лежать в обычной папке HFLinDroid во внутренней памяти, и ты сможешь кидать туда .iso сам."
                                else "Allow file access so ISOs and disks live in a normal HFLinDroid folder you can open and drop .iso files into.",
                                color = p.textPrimary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { openAllFilesAccess(ctx) },
                                colors = ButtonDefaults.buttonColors(containerColor = p.warning, contentColor = Color(0xFF1A1200)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(if (isRu) "Разрешить" else "Allow", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Content pane based on active tab
                when (activeTab) {
                    0 -> OsLibraryContent(
                        items = recentVms,
                        isGrid = isGridView,
                        emptyText = s.emptyRecentHint,
                        actionText = s.loadIso,
                        onActionClick = { isoPicker.launch(arrayOf("*/*")) },
                        onLaunch = onLaunchVm,
                        onOpenMemory = { memoryDialogVm = it }
                    )
                    1 -> OsLibraryContent(
                        items = vms,
                        isGrid = isGridView,
                        emptyText = s.emptyLibraryHint,
                        actionText = s.loadIso,
                        onActionClick = { isoPicker.launch(arrayOf("*/*")) },
                        onLaunch = onLaunchVm,
                        onOpenMemory = { memoryDialogVm = it }
                    )
                    2 -> DistroTemplatesContent(
                        isRu = isRu,
                        isGrid = isGridView,
                        onSelect = { tpl ->
                            val vm = tpl.configBuilder().copy(
                                allocatedDiskGb = tpl.recommendedDiskGb.coerceAtLeast(16)
                            )
                            repository.upsertVm(vm)
                            activeTab = 1
                            memoryDialogVm = vm
                        }
                    )
                }
            }

            // RIGHT VERTICAL SIDEBAR (Clean Console Menu Panel)
            Column(
                modifier = Modifier.width(232.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.Top
            ) {
                // Brand Header (Original HFLinDroid Linux Emblem — NO PSP)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HfBrandEmblem(accent = p.primary, accent2 = p.accent, modifier = Modifier.size(46.dp))
                    Column {
                        Text(
                            text = "HFLinDroid",
                            color = p.textPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp
                        )
                        Text(
                            text = BuildConfig.VERSION_NAME,
                            color = p.textMuted,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Stacked translucent action panel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = p.card.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, p.border.copy(alpha = 0.65f))
                ) {
                    Column {
                        SidebarMenuItem(
                            label = s.loadIso,
                            highlight = p.primary,
                            enabled = !importing
                        ) { isoPicker.launch(arrayOf("*/*")) }
                        HorizontalDivider(color = p.border.copy(alpha = 0.35f))
                        SidebarMenuItem(label = s.navLayouts) { onOpenLayouts() }
                        HorizontalDivider(color = p.border.copy(alpha = 0.35f))
                        SidebarMenuItem(label = s.navStorage) { onOpenStorage() }
                        HorizontalDivider(color = p.border.copy(alpha = 0.35f))
                        SidebarMenuItem(label = s.navSettings) { onOpenSettings() }
                        HorizontalDivider(color = p.border.copy(alpha = 0.35f))
                        SidebarMenuItem(label = s.about) { showAboutDialog = true }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Separate Exit button
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { activity?.finish() },
                    shape = RoundedCornerShape(10.dp),
                    color = p.card.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, p.border.copy(alpha = 0.65f))
                ) {
                    Text(
                        text = s.exit,
                        color = p.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }

    // Simple Per-OS Memory & Settings Dialog
    memoryDialogVm?.let { target ->
        OsQuickMemoryDialog(
            vm = target,
            repository = repository,
            runtime = runtime,
            isRu = isRu,
            onDismiss = { memoryDialogVm = null },
            onSave = { updated ->
                scope.launch {
                    var finalVm = updated
                    if (!finalVm.isRemoteVncOnly && runtime.resolveQemuImg(settings) != null) {
                        if (finalVm.diskPath.isBlank()) {
                            val safe = finalVm.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "os_disk" }
                            val f = File(repository.diskDir, "${safe}_${System.currentTimeMillis() % 10000}.qcow2")
                            runtime.createQcow2Disk(f, finalVm.allocatedDiskGb, settings).onSuccess {
                                finalVm = finalVm.copy(diskPath = f.absolutePath)
                            }
                        } else if (finalVm.allocatedDiskGb > target.allocatedDiskGb) {
                            val addGb = finalVm.allocatedDiskGb - target.allocatedDiskGb
                            runtime.resizeDisk(File(finalVm.diskPath), addGb, settings)
                        }
                    }
                    repository.upsertVm(finalVm)
                    memoryDialogVm = null
                }
            },
            onLaunch = { updated ->
                repository.upsertVm(updated)
                memoryDialogVm = null
                onLaunchVm(updated)
            },
            onDelete = {
                repository.deleteVmWithFiles(target)
                memoryDialogVm = null
            },
            onOpenPro = { updated ->
                repository.upsertVm(updated)
                memoryDialogVm = null
                onOpenProEditor(updated)
            }
        )
    }

    // About Dialog
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = p.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HfBrandEmblem(p.primary, p.accent, Modifier.size(30.dp))
                    Text("HFLinDroid ${BuildConfig.VERSION_NAME}", color = p.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    (if (isRu) {
                        "Карманный Linux-ПК и игровой эмулятор для Android.\n\n" +
                            "• Загружай любой .ISO — своя память RAM и диск для каждой ОС\n" +
                            "• Плавающая клавиатура, игровой multi-touch оверлей и редактор раскладок\n" +
                            "• Режим Remote VNC для ПК/Termux\n\n"
                    } else {
                        "Pocket Linux PC & gaming emulator for Android.\n\n" +
                            "• Load any .ISO with dedicated RAM and disk per OS\n" +
                            "• Floating PC keyboard, semi-transparent gaming HUD & custom layout editor\n" +
                            "• Remote VNC mode for PC/Termux\n\n"
                    }) +
                        "Engine: ${if (hasQemu) runtime.meta.qemuVersion else "Lite / VNC"} • " +
                        "KVM: ${if (hasKvm) "YES" else "NO (TCG)"}\n" +
                        "License: MIT",
                    color = p.textMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text(s.close, color = p.primary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun OsLibraryContent(
    items: List<VmConfig>,
    isGrid: Boolean,
    emptyText: String,
    actionText: String,
    onActionClick: () -> Unit,
    onLaunch: (VmConfig) -> Unit,
    onOpenMemory: (VmConfig) -> Unit
) {
    val p = LocalHfPalette.current

    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = p.card.copy(alpha = 0.62f),
                border = BorderStroke(1.dp, p.border.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = emptyText,
                        color = p.textMuted,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onActionClick,
                        colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = Color(0xFF041016)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(actionText, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    if (isGrid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 178.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(items, key = { it.id }) { vm ->
                val accent = Color(vm.accentHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onLaunch(vm) },
                    shape = RoundedCornerShape(12.dp),
                    color = p.card.copy(alpha = 0.85f),
                    border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f))
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Subtle colored banner glow
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accent.copy(alpha = 0.28f), Color.Transparent)
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = 0.22f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        vm.badge,
                                        color = accent,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(p.bg.copy(alpha = 0.65f))
                                        .clickable { onOpenMemory(vm) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Tune, "Memory", tint = p.textPrimary, modifier = Modifier.size(16.dp))
                                }
                            }
                            Column {
                                Text(
                                    vm.name,
                                    color = p.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                val memText = if (vm.isRemoteVncOnly) {
                                    "VNC ${vm.remoteHost}:${vm.remotePort}"
                                } else {
                                    "${formatRam(vm.ramMb)} • ${vm.allocatedDiskGb} GB • ${vm.cpuCores}c"
                                }
                                Text(
                                    memText,
                                    color = p.textMuted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(items, key = { it.id }) { vm ->
                val accent = Color(vm.accentHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onLaunch(vm) },
                    shape = RoundedCornerShape(10.dp),
                    color = p.card.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                vm.badge.take(4),
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vm.name, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = if (vm.isRemoteVncOnly) {
                                "VNC ${vm.remoteHost}:${vm.remotePort}"
                            } else {
                                "${formatRam(vm.ramMb)} RAM • ${vm.allocatedDiskGb} GB Disk • ${vm.cpuCores}c" +
                                    if (vm.isoPath.isNotBlank()) " • ${File(vm.isoPath).name}" else ""
                            }
                            Text(sub, color = p.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onOpenMemory(vm) }) {
                            Icon(Icons.Default.Tune, "Memory", tint = p.textPrimary)
                        }
                        IconButton(
                            onClick = { onLaunch(vm) },
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(accent)
                        ) {
                            Icon(Icons.Default.PlayArrow, "Launch", tint = Color(0xFF041016))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DistroTemplatesContent(
    isRu: Boolean,
    isGrid: Boolean,
    onSelect: (Presets.DistroTemplate) -> Unit
) {
    val p = LocalHfPalette.current
    if (isGrid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 185.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(Presets.distroTemplates, key = { it.id }) { tpl ->
                val accent = Color(tpl.accentHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(tpl) },
                    shape = RoundedCornerShape(12.dp),
                    color = p.card.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(tpl.badge, color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                            if (tpl.recommendedDiskGb > 0) {
                                Text("${tpl.recommendedDiskGb} GB", color = p.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Column {
                            Text(tpl.name, color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (isRu) tpl.descriptionRu else tpl.descriptionEn,
                                color = p.textMuted,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(Presets.distroTemplates, key = { it.id }) { tpl ->
                val accent = Color(tpl.accentHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(tpl) },
                    shape = RoundedCornerShape(10.dp),
                    color = p.card.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.2f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(tpl.badge, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.name, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (isRu) tpl.descriptionRu else tpl.descriptionEn,
                                color = p.textMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Default.Add, null, tint = accent)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OsQuickMemoryDialog(
    vm: VmConfig,
    repository: StorageRepository,
    runtime: QemuRuntime,
    isRu: Boolean,
    onDismiss: () -> Unit,
    onSave: (VmConfig) -> Unit,
    onLaunch: (VmConfig) -> Unit,
    onDelete: () -> Unit,
    onOpenPro: (VmConfig) -> Unit
) {
    val p = LocalHfPalette.current
    val s = Strings.of(if (isRu) AppLanguage.RU else AppLanguage.EN)
    val profiles by repository.profiles.collectAsState()
    var draft by remember(vm.id) { mutableStateOf(vm) }
    var confirmDelete by remember(vm.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = {
            Text(s.osMemoryTitle, color = p.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = { Text(if (isRu) "Название ОС" else "OS Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!draft.isRemoteVncOnly) {
                    SettingSliderRow(
                        title = s.ramLabel,
                        valueText = formatRam(draft.ramMb),
                        value = draft.ramMb.toFloat(),
                        valueRange = 512f..8192f,
                        steps = 29
                    ) { v ->
                        draft = draft.copy(ramMb = ((v / 256f).roundToInt() * 256).coerceAtLeast(512))
                    }
                    SettingSliderRow(
                        title = s.diskLabel,
                        valueText = "${draft.allocatedDiskGb} GB",
                        value = draft.allocatedDiskGb.toFloat(),
                        valueRange = 4f..128f
                    ) { v ->
                        draft = draft.copy(allocatedDiskGb = v.roundToInt().coerceAtLeast(4))
                    }
                    SettingSliderRow(
                        title = s.cpuLabel,
                        valueText = "${draft.cpuCores}",
                        value = draft.cpuCores.toFloat(),
                        valueRange = 1f..8f,
                        steps = 6
                    ) { v ->
                        draft = draft.copy(cpuCores = v.roundToInt())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChipPill(s.bootFromIso, draft.bootOrder == BootOrder.CD_THEN_DISK || draft.bootOrder == BootOrder.CD_ONLY, onClick = {
                            draft = draft.copy(bootOrder = BootOrder.CD_THEN_DISK)
                        })
                        ChoiceChipPill(s.bootFromDisk, draft.bootOrder == BootOrder.DISK_ONLY || draft.bootOrder == BootOrder.DISK_THEN_CD, onClick = {
                            draft = draft.copy(bootOrder = BootOrder.DISK_ONLY)
                        })
                    }
                }
                Text(s.navLayouts, color = p.textMuted, fontSize = 11.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    profiles.forEach { prof ->
                        ChoiceChipPill(prof.name, draft.defaultInputProfileId == prof.id, onClick = {
                            draft = draft.copy(defaultInputProfileId = prof.id)
                        })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        if (confirmDelete) onDelete() else confirmDelete = true
                    }) {
                        Icon(Icons.Default.Delete, null, tint = p.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (confirmDelete) {
                                if (isRu) "Точно? Удалить ОС, диск и .iso" else "Sure? Delete OS, disk and .iso"
                            } else s.delete,
                            color = p.danger,
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(onClick = { onOpenPro(draft) }) {
                        Text(s.proSettings, fontSize = 11.sp, color = p.primary)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel, color = p.textMuted) }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onSave(draft) }) {
                    Text(s.save, color = p.primary, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onLaunch(draft) },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = Color(0xFF041016))
                ) {
                    Text(s.launch, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    )
}

@Composable
private fun SidebarMenuItem(
    label: String,
    highlight: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = LocalHfPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> p.textMuted.copy(alpha = 0.5f)
                highlight != null -> highlight
                else -> p.textPrimary
            },
            fontSize = 14.sp,
            fontWeight = if (highlight != null) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openAllFilesAccess(ctx: android.content.Context) {
    runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val i = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${ctx.packageName}")
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } else {
            val i = android.content.Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${ctx.packageName}")
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }
    }.onFailure {
        runCatching {
            ctx.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

@Composable
private fun HfBrandEmblem(accent: Color, accent2: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .clip(RoundedCornerShape(22))
            .background(Color(0xFF2F6FD6)),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(io.hflindroid.app.R.drawable.ic_launcher_foreground),
            contentDescription = "HFLinDroid",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = 1.55f, scaleY = 1.55f)
        )
    }
}

@Composable
private fun ConsoleBackdrop(bgTop: Color, bgBottom: Color, tint: Color) {
    val infinite = rememberInfiniteTransition(label = "backdrop")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "drift"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(bgTop, lerp(bgBottom, tint, 0.14f)),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        )
        // Subtle drifting geometric console glyphs (Linux/chip outline aesthetic)
        val stroke = Stroke(width = 2.2f)
        val gColor = Color.White.copy(alpha = 0.06f)
        val count = 18
        for (i in 0 until count) {
            val seedX = ((i * 197 + 43) % 100) / 100f
            val seedY = ((i * 131 + 17) % 100) / 100f
            val px = ((seedX + drift * (if (i % 2 == 0) 0.12f else -0.08f)) % 1f + 1f) % 1f * size.width
            val py = ((seedY - drift * 0.16f) % 1f + 1f) % 1f * size.height
            val r = 12f + (i % 4) * 5f
            when (i % 4) {
                0 -> drawCircle(gColor, radius = r, center = Offset(px, py), style = stroke)
                1 -> rotate(degrees = (i * 23f + drift * 60f), pivot = Offset(px, py)) {
                    drawRect(gColor, topLeft = Offset(px - r, py - r), size = Size(r * 2, r * 2), style = stroke)
                }
                2 -> { // Small "+" crosshair
                    drawLine(gColor, Offset(px - r, py), Offset(px + r, py), strokeWidth = 2.2f)
                    drawLine(gColor, Offset(px, py - r), Offset(px, py + r), strokeWidth = 2.2f)
                }
                3 -> { // Minimal chevron ">"
                    val p = Path().apply {
                        moveTo(px - r * 0.5f, py - r * 0.6f)
                        lineTo(px + r * 0.5f, py)
                        lineTo(px - r * 0.5f, py + r * 0.6f)
                    }
                    drawPath(p, color = gColor, style = stroke)
                }
            }
        }
    }
}

private fun formatRam(ramMb: Int): String {
    return if (ramMb >= 1024 && ramMb % 1024 == 0) "${ramMb / 1024} GB"
    else if (ramMb >= 1024) String.format("%.1f GB", ramMb / 1024f)
    else "$ramMb MB"
}
