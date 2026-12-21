package io.hflindroid.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.InputProfile
import io.hflindroid.app.data.StorageRepository
import io.hflindroid.app.data.Strings
import io.hflindroid.app.ui.components.HfBadge
import io.hflindroid.app.ui.components.HfCard
import io.hflindroid.app.ui.components.SectionHeader
import io.hflindroid.app.ui.overlay.LayoutEditorOverlay
import io.hflindroid.app.ui.theme.LocalHfPalette
import java.util.UUID

@Composable
fun LayoutsScreen(repository: StorageRepository) {
    val p = LocalHfPalette.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val profiles by repository.profiles.collectAsState()
    val settings by repository.settings.collectAsState()
    val s = Strings.of(settings.language)

    var editingProfile by remember { mutableStateOf<InputProfile?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    if (editingProfile != null) {
        Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
            LayoutEditorOverlay(
                initialProfile = editingProfile!!,
                initialSnapGrid = settings.editorSnapGrid,
                onSave = { updated ->
                    repository.saveProfile(updated)
                    editingProfile = null
                    Toast.makeText(ctx, "Saved profile: ${updated.name}", Toast.LENGTH_SHORT).show()
                },
                onCancel = { editingProfile = null },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(s.profilesTitle, trailing = "${profiles.size}")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        editingProfile = InputProfile(
                            id = UUID.randomUUID().toString(),
                            name = "Custom Layout",
                            description = "Created in HFLinDroid Editor",
                            builtIn = false
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = Color(0xFF041016)),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.newProfile, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { showImportDialog = true }) {
                    Icon(Icons.Default.Download, null, tint = p.textPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.importJson, color = p.textPrimary)
                }
            }
        }

        items(profiles, key = { it.id }) { prof ->
            HfCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (prof.builtIn) p.border else p.accent.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(prof.name, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            HfBadge(if (prof.builtIn) "PRESET" else "CUSTOM", if (prof.builtIn) p.primary else p.accent)
                        }
                        if (prof.description.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(prof.description, color = p.textMuted, fontSize = 11.5.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${prof.controls.size} controls • α=${(prof.globalOpacity * 100).toInt()}% • ${String.format("%.2f", prof.globalScale)}x",
                            color = p.primary.copy(alpha = 0.85f),
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { editingProfile = prof },
                        modifier = Modifier.weight(1f).height(38.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.cardElevated, contentColor = p.textPrimary)
                    ) {
                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.editLayout, fontSize = 12.sp)
                    }
                    IconButton(
                        onClick = {
                            val clone = prof.copy(
                                id = UUID.randomUUID().toString(),
                                name = "${prof.name} Copy",
                                builtIn = false
                            )
                            repository.saveProfile(clone)
                            Toast.makeText(ctx, "Cloned!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.cardElevated)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, tint = p.textMuted, modifier = Modifier.size(17.dp))
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(repository.exportProfileJson(prof)))
                            Toast.makeText(ctx, "JSON copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.cardElevated)
                    ) {
                        Icon(Icons.Default.Upload, s.exportJson, tint = p.primary, modifier = Modifier.size(17.dp))
                    }
                    if (!prof.builtIn) {
                        IconButton(
                            onClick = { repository.deleteProfile(prof.id) },
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.cardElevated)
                        ) {
                            Icon(Icons.Default.Delete, s.delete, tint = p.danger, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = p.surface,
            title = { Text(s.importJson, color = p.textPrimary) },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("Paste layout JSON") },
                    modifier = Modifier.fillMaxWidth().height(180.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repository.importProfileJson(importText)
                        .onSuccess {
                            showImportDialog = false
                            importText = ""
                            Toast.makeText(ctx, "Imported: ${it.name}", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            Toast.makeText(ctx, "Invalid JSON: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                }) { Text("Import", color = p.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(s.cancel) }
            }
        )
    }
}
