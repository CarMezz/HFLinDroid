package io.hflindroid.app.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.hflindroid.app.engine.VmSessionManager
import io.hflindroid.app.ui.theme.LocalHfPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class KbKey(val id: String, val label: String, val weight: Float = 1f, val isMod: Boolean = false)

@Composable
fun FloatingKeyboard(
    session: VmSessionManager,
    initialOpacity: Float,
    initialScale: Float,
    initialCompact: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalHfPalette.current
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var opacity by remember { mutableStateOf(initialOpacity) }
    var scale by remember { mutableStateOf(initialScale) }
    var compact by remember { mutableStateOf(initialCompact) }
    var showFnRow by remember { mutableStateOf(false) }
    var showImeInput by remember { mutableStateOf(false) }
    var imeText by remember { mutableStateOf("") }

    // 0 = released, 1 = latched (auto-release after next key), 2 = locked
    val modState = remember { mutableStateMapOf<String, Int>() }

    fun tapKey(keyId: String) {
        if (keyId in listOf("ctrl_l", "alt_l", "shift_l", "super_l")) {
            val cur = modState[keyId] ?: 0
            val next = (cur + 1) % 3
            modState[keyId] = next
            session.sendKey(keyId, next > 0)
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            session.sendKey(keyId, true)
            delay(35)
            session.sendKey(keyId, false)
            val toRelease = modState.filterValues { it == 1 }.keys.toList()
            toRelease.forEach { mod ->
                session.sendKey(mod, false)
                modState[mod] = 0
            }
        }
    }

    val panelWidth = ((if (compact) 420f else 650f) * scale).dp

    Surface(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .widthIn(min = 280.dp, max = panelWidth),
        shape = RoundedCornerShape(16.dp),
        color = p.surface.copy(alpha = opacity.coerceIn(0.30f, 0.98f)),
        border = BorderStroke(1.2.dp, p.primary.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Drag Handle & Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX += dragAmount.x
                            offsetY += dragAmount.y
                        }
                    }
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.DragIndicator, null, tint = p.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    "PC KB",
                    color = p.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.width(8.dp))
                MiniActionPill("Fn", showFnRow) { showFnRow = !showFnRow }
                Spacer(Modifier.width(4.dp))
                MiniActionPill("CAD", false) { session.sendCtrlAltDel() }
                Spacer(Modifier.width(4.dp))
                MiniActionPill("IME", showImeInput) { showImeInput = !showImeInput }
                Spacer(Modifier.weight(1f))
                Slider(
                    value = opacity,
                    onValueChange = { opacity = it },
                    valueRange = 0.30f..0.98f,
                    modifier = Modifier.width(68.dp).height(20.dp)
                )
                IconButton(
                    onClick = { compact = !compact },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        if (compact) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess,
                        contentDescription = "Toggle size",
                        tint = p.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Close, null, tint = p.danger, modifier = Modifier.size(18.dp))
                }
            }

            // Optional Native Android IME Text Bridge (Russian / English / Emoji / Paste!)
            if (showImeInput) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = imeText,
                        onValueChange = { imeText = it },
                        singleLine = true,
                        placeholder = { Text("RU / EN text → VM...", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.primary,
                            unfocusedBorderColor = p.border
                        )
                    )
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = {
                        if (imeText.isNotEmpty()) {
                            session.sendText(imeText)
                            imeText = ""
                        }
                    }) {
                        Icon(Icons.Default.Send, null, tint = p.accent)
                    }
                    IconButton(onClick = {
                        session.sendText(imeText + "\n")
                        imeText = ""
                    }) {
                        Icon(Icons.Default.Keyboard, null, tint = p.primary)
                    }
                }
            }

            // Function Row (F1-F12)
            if (showFnRow) {
                KeyRow((1..12).map { KbKey("f$it", "F$it") }, modState, scale) { tapKey(it) }
                Spacer(Modifier.height(4.dp))
            }

            if (compact) {
                KeyRow(
                    listOf(
                        KbKey("esc", "ESC"),
                        KbKey("tab", "TAB"),
                        KbKey("ctrl_l", "CTRL", isMod = true),
                        KbKey("alt_l", "ALT", isMod = true),
                        KbKey("shift_l", "SHIFT", isMod = true),
                        KbKey("super_l", "WIN", isMod = true),
                        KbKey("backspace", "BKSP"),
                        KbKey("delete", "DEL")
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(4.dp))
                KeyRow(
                    listOf(
                        KbKey("home", "HOME"),
                        KbKey("end", "END"),
                        KbKey("pgup", "PGUP"),
                        KbKey("pgdn", "PGDN"),
                        KbKey("left", "←"),
                        KbKey("up", "↑"),
                        KbKey("down", "↓"),
                        KbKey("right", "→"),
                        KbKey("enter", "↵", weight = 1.2f)
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    QuickComboChip("^C", modifier = Modifier.weight(1f)) { session.sendCombo(listOf("ctrl_l", "c")) }
                    QuickComboChip("^V", modifier = Modifier.weight(1f)) { session.sendCombo(listOf("ctrl_l", "v")) }
                    QuickComboChip("^Z", modifier = Modifier.weight(1f)) { session.sendCombo(listOf("ctrl_l", "z")) }
                    QuickComboChip("^Alt+T", modifier = Modifier.weight(1.2f)) { session.sendCombo(listOf("ctrl_l", "alt_l", "t")) }
                    QuickComboChip("Alt+Tab", modifier = Modifier.weight(1.2f)) { session.sendCombo(listOf("alt_l", "tab")) }
                    QuickComboChip("Alt+F4", modifier = Modifier.weight(1.2f)) { session.sendCombo(listOf("alt_l", "f4")) }
                }
            } else {
                // Full PC QWERTY layout
                KeyRow(
                    listOf(
                        KbKey("esc", "ESC"), KbKey("1", "1"), KbKey("2", "2"), KbKey("3", "3"),
                        KbKey("4", "4"), KbKey("5", "5"), KbKey("6", "6"), KbKey("7", "7"),
                        KbKey("8", "8"), KbKey("9", "9"), KbKey("0", "0"), KbKey("minus", "-"),
                        KbKey("equal", "="), KbKey("backspace", "BKSP", 1.5f)
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(3.dp))
                KeyRow(
                    listOf(
                        KbKey("tab", "TAB", 1.3f), KbKey("q", "Q"), KbKey("w", "W"), KbKey("e", "E"),
                        KbKey("r", "R"), KbKey("t", "T"), KbKey("y", "Y"), KbKey("u", "U"),
                        KbKey("i", "I"), KbKey("o", "O"), KbKey("p", "P"),
                        KbKey("bracket_l", "["), KbKey("bracket_r", "]"), KbKey("backslash", "\\")
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(3.dp))
                KeyRow(
                    listOf(
                        KbKey("caps", "CAPS", 1.5f), KbKey("a", "A"), KbKey("s", "S"), KbKey("d", "D"),
                        KbKey("f", "F"), KbKey("g", "G"), KbKey("h", "H"), KbKey("j", "J"),
                        KbKey("k", "K"), KbKey("l", "L"), KbKey("semicolon", ";"),
                        KbKey("apostrophe", "'"), KbKey("enter", "ENTER", 1.7f)
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(3.dp))
                KeyRow(
                    listOf(
                        KbKey("shift_l", "SHIFT", 1.8f, true), KbKey("z", "Z"), KbKey("x", "X"),
                        KbKey("c", "C"), KbKey("v", "V"), KbKey("b", "B"), KbKey("n", "N"),
                        KbKey("m", "M"), KbKey("comma", ","), KbKey("period", "."),
                        KbKey("slash", "/"), KbKey("up", "↑"), KbKey("delete", "DEL", 1.2f)
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
                Spacer(Modifier.height(3.dp))
                KeyRow(
                    listOf(
                        KbKey("ctrl_l", "CTRL", 1.2f, true),
                        KbKey("super_l", "WIN", 1.1f, true),
                        KbKey("alt_l", "ALT", 1.1f, true),
                        KbKey("space", "SPACE", 4.0f),
                        KbKey("grave", "`"),
                        KbKey("left", "←"),
                        KbKey("down", "↓"),
                        KbKey("right", "→")
                    ),
                    modState,
                    scale
                ) { tapKey(it) }
            }
        }
    }
}

@Composable
private fun KeyRow(
    keys: List<KbKey>,
    modState: Map<String, Int>,
    scale: Float,
    onTap: (String) -> Unit
) {
    val p = LocalHfPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        keys.forEach { k ->
            val st = modState[k.id] ?: 0
            val bg = when (st) {
                2 -> p.secondary.copy(alpha = 0.85f)
                1 -> p.primary.copy(alpha = 0.80f)
                else -> p.cardElevated.copy(alpha = 0.92f)
            }
            val fg = if (st > 0) Color(0xFF041016) else p.textPrimary
            Box(
                modifier = Modifier
                    .weight(k.weight)
                    .height((34f * scale.coerceIn(0.75f, 1.35f)).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .clickable { onTap(k.id) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = k.label,
                    color = fg,
                    fontSize = 10.sp,
                    fontWeight = if (k.isMod || st > 0) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniActionPill(label: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalHfPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) p.primary.copy(alpha = 0.25f) else p.cardElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(label, color = if (active) p.primary else p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickComboChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalHfPalette.current
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(p.primary.copy(alpha = 0.14f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = p.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}
