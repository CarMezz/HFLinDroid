package io.hflindroid.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.AppLanguage
import io.hflindroid.app.data.AppThemeId
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.Strings
import io.hflindroid.app.engine.PerformanceTuner
import io.hflindroid.app.engine.QemuRuntime
import io.hflindroid.app.ui.components.ChoiceChipPill
import io.hflindroid.app.ui.components.HfCard
import io.hflindroid.app.ui.components.SectionHeader
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.components.SettingToggleRow
import io.hflindroid.app.ui.theme.LocalHfPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    repository: StorageRepository,
    runtime: QemuRuntime
) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val settings by repository.settings.collectAsState()
    val s = Strings.of(settings.language)
    val isRu = settings.language == AppLanguage.RU
    val meta = runtime.meta
    val tuner = remember { PerformanceTuner(ctx) }
    val hw = remember { tuner.detectHardware() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(s.language)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChipPill("Русский", settings.language == AppLanguage.RU, onClick = {
                        repository.saveSettings(settings.copy(language = AppLanguage.RU))
                    })
                    ChoiceChipPill("English", settings.language == AppLanguage.EN, onClick = {
                        repository.saveSettings(settings.copy(language = AppLanguage.EN))
                    })
                }
                Spacer(Modifier.height(12.dp))
                SectionHeader(s.theme)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeId.entries.forEach { t ->
                        ChoiceChipPill(
                            if (settings.language == AppLanguage.RU) t.displayNameRu else t.displayNameEn,
                            settings.themeId == t,
                            onClick = { repository.saveSettings(settings.copy(themeId = t)) }
                        )
                    }
                }
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(s.mouseDefaults)
                Spacer(Modifier.height(6.dp))
                SettingSliderRow(s.sensitivity, "${String.format("%.2f", settings.mouseSensitivity)}x", settings.mouseSensitivity, 0.2f..4.0f) {
                    repository.saveSettings(settings.copy(mouseSensitivity = it))
                }
                SettingSliderRow("Scroll Speed", "${String.format("%.2f", settings.scrollSpeed)}x", settings.scrollSpeed, 0.3f..3.0f) {
                    repository.saveSettings(settings.copy(scrollSpeed = it))
                }
                SettingToggleRow(s.acceleration, null, settings.mouseAcceleration) {
                    repository.saveSettings(settings.copy(mouseAcceleration = it))
                }
                SettingToggleRow(s.naturalScroll, null, settings.naturalScroll) {
                    repository.saveSettings(settings.copy(naturalScroll = it))
                }
                SettingToggleRow(s.invertY, null, settings.invertMouseY) {
                    repository.saveSettings(settings.copy(invertMouseY = it))
                }
                SettingToggleRow(s.virtualCursor, null, settings.showVirtualCursor) {
                    repository.saveSettings(settings.copy(showVirtualCursor = it))
                }
                SettingToggleRow(s.tapToClick, null, settings.tapToClick) {
                    repository.saveSettings(settings.copy(tapToClick = it))
                }
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(s.keyboardDefaults)
                Spacer(Modifier.height(6.dp))
                SettingSliderRow(s.opacity, "${(settings.floatingKeyboardOpacity * 100).toInt()}%", settings.floatingKeyboardOpacity, 0.3f..0.98f) {
                    repository.saveSettings(settings.copy(floatingKeyboardOpacity = it))
                }
                SettingSliderRow(s.scale, "${String.format("%.2f", settings.floatingKeyboardScale)}x", settings.floatingKeyboardScale, 0.75f..1.35f) {
                    repository.saveSettings(settings.copy(floatingKeyboardScale = it))
                }
                SettingToggleRow(s.compactMode, null, settings.floatingKeyboardCompact) {
                    repository.saveSettings(settings.copy(floatingKeyboardCompact = it))
                }
                SettingToggleRow(s.haptics, null, settings.hapticFeedback) {
                    repository.saveSettings(settings.copy(hapticFeedback = it))
                }
                SettingToggleRow(s.fpsCounter, null, settings.showFpsCounter) {
                    repository.saveSettings(settings.copy(showFpsCounter = it))
                }
                SettingToggleRow(s.backgroundService, null, settings.runInBackgroundService) {
                    repository.saveSettings(settings.copy(runInBackgroundService = it))
                }
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(if (isRu) "Режим производительности" else "Performance Boost")
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = if (isRu) "Максимальный приоритет VM" else "High-Priority VM Mode",
                    subtitle = if (isRu) "WakeLock + SustainedPerformance + Hint API" else "WakeLock + SustainedPerformance + Hint API",
                    checked = settings.performanceMode
                ) {
                    repository.saveSettings(settings.copy(performanceMode = it))
                }
                SettingToggleRow(
                    title = if (isRu) "Привязка к старшим ядрам (taskset)" else "Pin QEMU to Big Cores (taskset)",
                    subtitle = if (hw.tasksetPath != null) "taskset: ${hw.tasksetPath} (cores ${hw.bigCoreIndices.joinToString(",")})"
                    else if (isRu) "taskset не найден — работает только системный планировщик" else "taskset not found on device",
                    checked = settings.pinToBigCores
                ) {
                    repository.saveSettings(settings.copy(pinToBigCores = it))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "RAM: ${hw.totalRamMb} MB (safe VM ≤ ${hw.safeVmRamMb} MB)\n" +
                        "CPU: ${hw.totalCores} cores • Big: [${hw.bigCoreIndices.joinToString(",")}] • Rec: ${hw.recommendedCores}c\n" +
                        "Rec TCG tb-size: ${hw.recommendedTbSizeMb} MB",
                    color = p.accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { tuner.openBatteryOptimizationSettings(ctx) }) {
                    Text(if (isRu) "Снять ограничения батареи (Android)" else "Disable Battery Restrictions")
                }
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(if (isRu) "Хранилище ОС" else "OS Storage")
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (isRu) "Сейчас: " else "Current: ") + repository.dataRoot.absolutePath + "\n" +
                        (if (isRu) "ISO: ISO/   Диски: Disks/   Общая папка: Shared/" else "ISO: ISO/   Disks: Disks/   Shared: Shared/"),
                    color = p.accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.customStorageDir,
                    onValueChange = { repository.saveSettings(settings.copy(customStorageDir = it)) },
                    label = { Text(if (isRu) "Своя папка (пусто = /HFLinDroid во внутренней памяти)" else "Custom folder (empty = /HFLinDroid on internal storage)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(s.runtimePaths)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Variant: ${meta.variant}\n" +
                        "QEMU: ${meta.qemuVersion}\n" +
                        "Libs: ${meta.libraryCount} • Firmware files: ${meta.firmwareCount}\n" +
                        "x86_64: ${if (runtime.hasBundledQemu(settings)) "OK" else "MISSING"}\n" +
                        "aarch64: ${if (runtime.hasAarch64(settings)) "OK" else "NOT BUNDLED"}\n" +
                        "KVM (/dev/kvm): ${if (runtime.isKvmAvailable()) "AVAILABLE" else "TCG MODE"}",
                    color = p.accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = settings.externalQemuBinaryDir,
                    onValueChange = { repository.saveSettings(settings.copy(externalQemuBinaryDir = it)) },
                    label = { Text("External QEMU bin dir (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = settings.externalFirmwareDir,
                    onValueChange = { repository.saveSettings(settings.copy(externalFirmwareDir = it)) },
                    label = { Text("External Firmware dir (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = {
                        repository.clearTmpCache()
                        Toast.makeText(ctx, "Cache cleared!", Toast.LENGTH_SHORT).show()
                    }) {
                        Text(s.clearCache)
                    }
                }
            }
        }
    }
}
