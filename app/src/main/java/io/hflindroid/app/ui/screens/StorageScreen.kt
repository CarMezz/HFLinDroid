package io.hflindroid.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DiscFull
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.Strings
import io.hflindroid.app.engine.QemuRuntime
import io.hflindroid.app.ui.components.HfBadge
import io.hflindroid.app.ui.components.HfCard
import io.hflindroid.app.ui.components.SectionHeader
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.theme.LocalHfPalette
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun StorageScreen(
    repository: StorageRepository,
    runtime: QemuRuntime
) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by repository.settings.collectAsState()
    val s = Strings.of(settings.language)

    var refreshKey by remember { mutableIntStateOf(0) }
    val files = remember(refreshKey) { repository.listStorageFiles() }
    val usedBytes = remember(refreshKey) { repository.totalUsedBytes() }
    var newDiskName by remember { mutableStateOf("linux_disk") }
    var newDiskSizeGb by remember { mutableIntStateOf(24) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    val isoImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        progress = 0f
        scope.launch {
            repository.importUriToStorage(uri, isIso = true) { copied, total ->
                progress = if (total > 0) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            }.onSuccess {
                Toast.makeText(ctx, "Imported ISO", Toast.LENGTH_SHORT).show()
                refreshKey++
            }.onFailure {
                Toast.makeText(ctx, "Error: ${it.message}", Toast.LENGTH_LONG).show()
            }
            importing = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HfCard(modifier = Modifier.fillMaxWidth(), borderColor = p.primary.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("HFLinDroid Storage", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Used: ${repository.formatBytes(usedBytes)}", color = p.primary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    OutlinedButton(onClick = { isoImporter.launch(arrayOf("*/*")) }, enabled = !importing) {
                        Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import ISO")
                    }
                }
                if (importing) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = p.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, null, tint = p.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${s.sharedFolderLabel}: ${repository.sharedDir.absolutePath}", color = p.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        item {
            HfCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(s.createDisk)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newDiskName,
                    onValueChange = { newDiskName = it },
                    label = { Text(s.diskName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                SettingSliderRow(s.diskSizeGb, "$newDiskSizeGb GB", newDiskSizeGb.toFloat(), 4f..256f) {
                    newDiskSizeGb = it.roundToInt()
                }
                Button(
                    onClick = {
                        scope.launch {
                            val safe = newDiskName.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "disk" }
                            val file = File(repository.diskDir, "$safe.qcow2")
                            runtime.createQcow2Disk(file, newDiskSizeGb, settings)
                                .onSuccess {
                                    Toast.makeText(ctx, "Created ${file.name}", Toast.LENGTH_SHORT).show()
                                    refreshKey++
                                }
                                .onFailure { Toast.makeText(ctx, "${it.message}", Toast.LENGTH_LONG).show() }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = Color(0xFF041016)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Create ${newDiskSizeGb}GB QCOW2", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            SectionHeader("${s.isosSection} & ${s.disksSection}", trailing = "${files.size}")
        }

        if (files.isEmpty()) {
            item {
                HfCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No files yet. Import an .ISO or create a QCOW2 virtual disk above.", color = p.textMuted, fontSize = 12.5.sp)
                }
            }
        } else {
            items(files, key = { it.path }) { item ->
                HfCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(
                            if (item.isIso) Icons.Default.DiscFull else Icons.Default.Storage,
                            null,
                            tint = if (item.isIso) p.primary else p.accent,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.name, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                HfBadge(if (item.isIso) "ISO" else "DISK", if (item.isIso) p.primary else p.accent)
                            }
                            Text(repository.formatBytes(item.sizeBytes), color = p.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (!item.isIso && item.name.endsWith(".qcow2", true)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        runtime.resizeDisk(File(item.path), 10, settings)
                                            .onSuccess {
                                                Toast.makeText(ctx, "+10GB OK", Toast.LENGTH_SHORT).show()
                                                refreshKey++
                                            }
                                            .onFailure { Toast.makeText(ctx, "${it.message}", Toast.LENGTH_LONG).show() }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) { Text("+10G", fontSize = 10.sp) }
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(onClick = {
                            repository.deleteFile(item.path)
                            refreshKey++
                        }) {
                            Icon(Icons.Default.Delete, null, tint = p.danger)
                        }
                    }
                }
            }
        }
    }
}
