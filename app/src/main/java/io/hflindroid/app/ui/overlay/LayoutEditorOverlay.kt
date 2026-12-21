package io.hflindroid.app.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.data.ControlShape
import io.hflindroid.app.data.ControlType
import io.hflindroid.app.data.InputProfile
import io.hflindroid.app.data.OverlayControl
import io.hflindroid.app.data.PcKeyMap
import io.hflindroid.app.ui.components.ChoiceChipPill
import io.hflindroid.app.ui.components.SettingSliderRow
import io.hflindroid.app.ui.components.SettingToggleRow
import io.hflindroid.app.ui.theme.LocalHfPalette
import java.util.UUID
import kotlin.math.roundToInt

private val accentSwatches = listOf(
    0xFF00E5FF, 0xFFFF2D78, 0xFFA8FF35, 0xFFFFB74D,
    0xFFB388FF, 0xFF38BDF8, 0xFF00FFA3, 0xFFCBD5E1
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayoutEditorOverlay(
    initialProfile: InputProfile,
    initialSnapGrid: Float,
    onSave: (InputProfile) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalHfPalette.current
    val density = LocalDensity.current

    var draft by remember(initialProfile) { mutableStateOf(initialProfile) }
    var selectedId by remember { mutableStateOf(initialProfile.controls.firstOrNull()?.id) }
    var snapGrid by remember { mutableStateOf(initialSnapGrid) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showKeyPicker by remember { mutableStateOf(false) }
    var showInspector by remember { mutableStateOf(true) }

    val selected = draft.controls.firstOrNull { it.id == selectedId }

    fun updateControl(id: String, transform: (OverlayControl) -> OverlayControl) {
        draft = draft.copy(
            controls = draft.controls.map { if (it.id == id) transform(it) else it }
        )
    }

    fun snap(v: Float): Float {
        if (snapGrid <= 0f) return v.coerceIn(0.03f, 0.97f)
        return ((v / snapGrid).roundToInt() * snapGrid).coerceIn(0.03f, 0.97f)
    }

    Box(modifier = modifier.fillMaxSize().background(Color(0x66000000))) {
        // Optional Snap Grid
        if (snapGrid > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = snapGrid.coerceAtLeast(0.025f)
                var x = step
                while (x < 1f) {
                    drawLine(Color.White.copy(alpha = 0.08f), Offset(x * size.width, 0f), Offset(x * size.width, size.height), 1f)
                    x += step
                }
                var y = step
                while (y < 1f) {
                    drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y * size.height), Offset(size.width, y * size.height), 1f)
                    y += step
                }
            }
        }

        // Draggable Controls Canvas
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

            draft.controls.forEach { ctrl ->
                val wDp = (ctrl.widthDp * draft.globalScale).dp
                val hDp = (ctrl.heightDp * draft.globalScale).dp
                val wPx = with(density) { wDp.toPx() }
                val hPx = with(density) { hDp.toPx() }
                val posX = (ctrl.x * widthPx - wPx / 2f).roundToInt()
                val posY = (ctrl.y * heightPx - hPx / 2f).roundToInt()
                val isSelected = ctrl.id == selectedId
                val accent = Color(ctrl.accentHex)
                val shape = when (ctrl.shape) {
                    ControlShape.CIRCLE -> CircleShape
                    ControlShape.PILL -> RoundedCornerShape(percent = 50)
                    ControlShape.ROUNDED_RECT -> RoundedCornerShape(12.dp)
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(posX, posY) }
                        .size(wDp, hDp)
                        .clip(shape)
                        .background(accent.copy(alpha = if (isSelected) 0.42f else (ctrl.opacity * draft.globalOpacity * 0.55f).coerceIn(0.15f, 0.7f)))
                        .border(if (isSelected) 2.5.dp else 1.2.dp, if (isSelected) Color.White else accent, shape)
                        .clickable {
                            selectedId = ctrl.id
                            showInspector = true
                        }
                        .pointerInput(ctrl.id, snapGrid, widthPx, heightPx) {
                            detectDragGestures(
                                onDragStart = { selectedId = ctrl.id },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    updateControl(ctrl.id) { cur ->
                                        cur.copy(
                                            x = (cur.x + dragAmount.x / widthPx).coerceIn(0.03f, 0.97f),
                                            y = (cur.y + dragAmount.y / heightPx).coerceIn(0.03f, 0.97f)
                                        )
                                    }
                                },
                                onDragEnd = {
                                    if (snapGrid > 0f) {
                                        updateControl(ctrl.id) { cur -> cur.copy(x = snap(cur.x), y = snap(cur.y)) }
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ctrl.label,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Top Bar
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(8.dp),
            shape = RoundedCornerShape(14.dp),
            color = p.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, p.primary.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "EDITOR • ${draft.name}",
                    color = p.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                ChoiceChipPill(
                    label = if (snapGrid > 0f) "Grid ${(snapGrid * 100).roundToInt()}%" else "Grid Off",
                    selected = snapGrid > 0f,
                    onClick = {
                        snapGrid = when {
                            snapGrid == 0f -> 0.025f
                            snapGrid < 0.04f -> 0.05f
                            else -> 0f
                        }
                    }
                )
                IconButton(onClick = { showAddDialog = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Add", tint = p.accent)
                }
                IconButton(onClick = { showInspector = !showInspector }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.GridOn, contentDescription = "Inspector", tint = p.textPrimary)
                }
                Button(
                    onClick = { onSave(draft) },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = Color(0xFF041016)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = p.danger)
                }
            }
        }

        // Bottom Compact Inspector Panel
        if (showInspector) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
                shape = RoundedCornerShape(16.dp),
                color = p.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, p.border)
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .height(if (selected != null) 156.dp else 92.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (selected == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = draft.name,
                                onValueChange = { draft = draft.copy(name = it) },
                                label = { Text("Profile name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                SettingSliderRow("Global Opacity", "${(draft.globalOpacity * 100).roundToInt()}%", draft.globalOpacity, 0.15f..1f) {
                                    draft = draft.copy(globalOpacity = it)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                SettingSliderRow("Scale", "${String.format("%.2f", draft.globalScale)}x", draft.globalScale, 0.6f..1.6f) {
                                    draft = draft.copy(globalScale = it)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = selected.label,
                                onValueChange = { v -> updateControl(selected.id) { it.copy(label = v) } },
                                label = { Text("Label") },
                                singleLine = true,
                                modifier = Modifier.width(120.dp)
                            )
                            Button(
                                onClick = { showKeyPicker = true },
                                colors = ButtonDefaults.buttonColors(containerColor = p.primary.copy(alpha = 0.2f), contentColor = p.primary)
                            ) {
                                val bindText = if (selected.keys.isEmpty()) selected.type.name else selected.keys.joinToString("+") { it.uppercase() }
                                Text("Keys: $bindText", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                val clone = selected.copy(
                                    id = UUID.randomUUID().toString(),
                                    x = (selected.x + 0.06f).coerceAtMost(0.95f),
                                    y = (selected.y + 0.04f).coerceAtMost(0.95f)
                                )
                                draft = draft.copy(controls = draft.controls + clone)
                                selectedId = clone.id
                            }) {
                                Icon(Icons.Default.ContentCopy, null, tint = p.textPrimary)
                            }
                            IconButton(onClick = {
                                draft = draft.copy(controls = draft.controls.filterNot { it.id == selected.id })
                                selectedId = draft.controls.firstOrNull()?.id
                            }) {
                                Icon(Icons.Default.Delete, null, tint = p.danger)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                SettingSliderRow("W", "${selected.widthDp.roundToInt()}dp", selected.widthDp, 32f..200f) { v ->
                                    updateControl(selected.id) {
                                        if (it.type == ControlType.DPAD_WASD || it.type == ControlType.DPAD_ARROWS) {
                                            it.copy(widthDp = v, heightDp = v)
                                        } else it.copy(widthDp = v)
                                    }
                                }
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SettingSliderRow("H", "${selected.heightDp.roundToInt()}dp", selected.heightDp, 28f..200f) { v ->
                                    updateControl(selected.id) { it.copy(heightDp = v) }
                                }
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                SettingSliderRow("Alpha", "${(selected.opacity * 100).roundToInt()}%", selected.opacity, 0.15f..1f) { v ->
                                    updateControl(selected.id) { it.copy(opacity = v) }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlShape.entries.forEach { sh ->
                                ChoiceChipPill(sh.name, selected.shape == sh, onClick = {
                                    updateControl(selected.id) { it.copy(shape = sh) }
                                })
                            }
                            accentSwatches.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(if (selected.accentHex == hex) 2.5.dp else 1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                                        .clickable { updateControl(selected.id) { it.copy(accentHex = hex) } }
                                )
                            }
                            Box(modifier = Modifier.width(150.dp)) {
                                SettingToggleRow("Toggle", null, selected.isToggle) { v ->
                                    updateControl(selected.id) { it.copy(isToggle = v) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = p.surface,
            title = { Text("Add Control", color = p.textPrimary) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val items = listOf(
                        ControlType.KEY to "Single Key",
                        ControlType.COMBO to "Combo / Macro",
                        ControlType.DPAD_WASD to "WASD Pad",
                        ControlType.DPAD_ARROWS to "Arrows Pad",
                        ControlType.MOUSE_LEFT to "Mouse LMB",
                        ControlType.MOUSE_RIGHT to "Mouse RMB",
                        ControlType.MOUSE_MIDDLE to "Mouse MMB",
                        ControlType.SCROLL_UP to "Scroll Up",
                        ControlType.SCROLL_DOWN to "Scroll Down",
                        ControlType.TRACKPAD_ZONE to "Trackpad Zone"
                    )
                    items.forEach { (type, lbl) ->
                        ChoiceChipPill(lbl, false, onClick = {
                            val newCtrl = when (type) {
                                ControlType.DPAD_WASD -> OverlayControl(type = type, label = "WASD", widthDp = 132f, heightDp = 132f, keys = listOf("w", "a", "s", "d"), x = 0.2f, y = 0.6f)
                                ControlType.DPAD_ARROWS -> OverlayControl(type = type, label = "ARROWS", widthDp = 132f, heightDp = 132f, keys = listOf("up", "left", "down", "right"), x = 0.2f, y = 0.6f)
                                ControlType.TRACKPAD_ZONE -> OverlayControl(type = type, label = "AIM", widthDp = 160f, heightDp = 120f, keys = emptyList(), shape = ControlShape.ROUNDED_RECT, x = 0.72f, y = 0.5f)
                                ControlType.COMBO -> OverlayControl(type = type, label = "^C", widthDp = 58f, heightDp = 42f, keys = listOf("ctrl_l", "c"), shape = ControlShape.ROUNDED_RECT, x = 0.5f, y = 0.45f)
                                ControlType.MOUSE_LEFT -> OverlayControl(type = type, label = "LMB", widthDp = 64f, heightDp = 64f, keys = emptyList(), accentHex = 0xFFFF2D78, x = 0.82f, y = 0.6f)
                                ControlType.MOUSE_RIGHT -> OverlayControl(type = type, label = "RMB", widthDp = 56f, heightDp = 56f, keys = emptyList(), accentHex = 0xFFB388FF, x = 0.74f, y = 0.48f)
                                ControlType.MOUSE_MIDDLE -> OverlayControl(type = type, label = "MMB", widthDp = 52f, heightDp = 42f, keys = emptyList(), shape = ControlShape.ROUNDED_RECT, x = 0.74f, y = 0.34f)
                                ControlType.SCROLL_UP -> OverlayControl(type = type, label = "▲", widthDp = 40f, heightDp = 44f, keys = emptyList(), shape = ControlShape.ROUNDED_RECT, x = 0.92f, y = 0.52f)
                                ControlType.SCROLL_DOWN -> OverlayControl(type = type, label = "▼", widthDp = 40f, heightDp = 44f, keys = emptyList(), shape = ControlShape.ROUNDED_RECT, x = 0.92f, y = 0.68f)
                                ControlType.KEY -> OverlayControl(type = type, label = "E", widthDp = 54f, heightDp = 54f, keys = listOf("e"), x = 0.5f, y = 0.5f)
                            }
                            draft = draft.copy(controls = draft.controls + newCtrl)
                            selectedId = newCtrl.id
                            showAddDialog = false
                        })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("Close") } }
        )
    }

    if (showKeyPicker && selected != null) {
        var activeCat by remember { mutableStateOf("Letters") }
        AlertDialog(
            onDismissRequest = { showKeyPicker = false },
            containerColor = p.surface,
            title = { Text("Bind Keys (${selected.label})", color = p.textPrimary) },
            text = {
                Column(modifier = Modifier.height(340.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Selected: ${selected.keys.joinToString(" + ").uppercase().ifBlank { "(none)" }}",
                        color = p.accent,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PcKeyMap.categories().forEach { cat ->
                            ChoiceChipPill(cat, activeCat == cat, onClick = { activeCat = cat })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PcKeyMap.allKeys.filter { it.category == activeCat }.forEach { kDef ->
                            val isOn = kDef.id in selected.keys
                            ChoiceChipPill(kDef.label, isOn, onClick = {
                                updateControl(selected.id) { cur ->
                                    val newKeys = if (cur.type == ControlType.COMBO || cur.type == ControlType.DPAD_WASD || cur.type == ControlType.DPAD_ARROWS) {
                                        if (isOn) cur.keys - kDef.id else (cur.keys + kDef.id).take(4)
                                    } else {
                                        listOf(kDef.id)
                                    }
                                    val newLabel = if (cur.type == ControlType.KEY) kDef.label else cur.label
                                    cur.copy(keys = newKeys, label = newLabel)
                                }
                            })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showKeyPicker = false }) { Text("Done", color = p.primary) }
            }
        )
    }
}
