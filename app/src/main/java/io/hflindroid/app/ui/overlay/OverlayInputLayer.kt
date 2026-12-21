package io.hflindroid.app.ui.overlay

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import io.hflindroid.app.engine.VmSessionManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OverlayInputLayer(
    profile: InputProfile,
    session: VmSessionManager,
    globalHaptics: Boolean,
    mouseSensitivity: Float,
    invertY: Boolean,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val toggledStates = remember(profile.id) { mutableStateMapOf<String, Boolean>() }

    // Ensure sticky keys/buttons release cleanly when leaving overlay or switching profile
    DisposableEffect(profile.id) {
        onDispose {
            toggledStates.forEach { (id, active) ->
                if (active) {
                    val ctrl = profile.controls.firstOrNull { it.id == id } ?: return@forEach
                    when (ctrl.type) {
                        ControlType.KEY -> ctrl.keys.forEach { session.sendKey(it, false) }
                        ControlType.MOUSE_LEFT -> session.setMouseButton(1, false)
                        ControlType.MOUSE_MIDDLE -> session.setMouseButton(2, false)
                        ControlType.MOUSE_RIGHT -> session.setMouseButton(4, false)
                        else -> Unit
                    }
                }
            }
            toggledStates.clear()
        }
    }

    fun vibrateIfAllowed(ctrl: OverlayControl) {
        if (globalHaptics && ctrl.haptic) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        profile.controls.forEach { ctrl ->
            val wDp = (ctrl.widthDp * profile.globalScale).dp
            val hDp = (ctrl.heightDp * profile.globalScale).dp
            val wPx = with(density) { wDp.toPx() }
            val hPx = with(density) { hDp.toPx() }
            val posX = (ctrl.x * widthPx - wPx / 2f).roundToInt()
            val posY = (ctrl.y * heightPx - hPx / 2f).roundToInt()
            val alpha = (ctrl.opacity * profile.globalOpacity).coerceIn(0.08f, 0.98f)
            val accent = Color(ctrl.accentHex)

            when (ctrl.type) {
                ControlType.DPAD_WASD, ControlType.DPAD_ARROWS -> {
                    VirtualDpadControl(
                        control = ctrl,
                        alpha = alpha,
                        accent = accent,
                        session = session,
                        onHaptic = { vibrateIfAllowed(ctrl) },
                        modifier = Modifier
                            .offset { IntOffset(posX, posY) }
                            .size(wDp, hDp)
                    )
                }

                ControlType.TRACKPAD_ZONE -> {
                    var lastTx by remember { mutableStateOf(0f) }
                    var lastTy by remember { mutableStateOf(0f) }
                    var activePointer by remember { mutableStateOf(-1) }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(posX, posY) }
                            .size(wDp, hDp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(accent.copy(alpha = alpha * 0.16f))
                            .border(1.5.dp, accent.copy(alpha = alpha * 0.7f), RoundedCornerShape(16.dp))
                            .pointerInteropFilter { ev ->
                                when (ev.actionMasked) {
                                    MotionEvent.ACTION_DOWN -> {
                                        activePointer = ev.getPointerId(0)
                                        lastTx = ev.x
                                        lastTy = ev.y
                                        true
                                    }
                                    MotionEvent.ACTION_MOVE -> {
                                        val idx = ev.findPointerIndex(activePointer)
                                        if (idx >= 0) {
                                            val dx = (ev.getX(idx) - lastTx) * mouseSensitivity
                                            var dy = (ev.getY(idx) - lastTy) * mouseSensitivity
                                            if (invertY) dy = -dy
                                            session.movePointerRelative(dx, dy)
                                            lastTx = ev.getX(idx)
                                            lastTy = ev.getY(idx)
                                        }
                                        true
                                    }
                                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                        activePointer = -1
                                        true
                                    }
                                    else -> false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ctrl.label.ifBlank { "AIM" },
                            color = accent.copy(alpha = alpha),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                else -> {
                    var pressed by remember { mutableStateOf(false) }
                    val isToggled = toggledStates[ctrl.id] == true
                    val shape = when (ctrl.shape) {
                        ControlShape.CIRCLE -> CircleShape
                        ControlShape.PILL -> RoundedCornerShape(percent = 50)
                        ControlShape.ROUNDED_RECT -> RoundedCornerShape(12.dp)
                    }
                    val active = pressed || isToggled
                    val fillAlpha = if (active) (alpha + 0.30f).coerceAtMost(0.95f) else alpha * 0.36f
                    val borderAlpha = if (active) 1f else (alpha + 0.18f).coerceAtMost(0.9f)

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(posX, posY) }
                            .size(wDp, hDp)
                            .clip(shape)
                            .background(if (active) accent.copy(alpha = fillAlpha) else Color(0xFF0A0E17).copy(alpha = fillAlpha + 0.2f))
                            .border(if (active) 2.dp else 1.25.dp, accent.copy(alpha = borderAlpha), shape)
                            .pointerInteropFilter { ev ->
                                when (ev.actionMasked) {
                                    MotionEvent.ACTION_DOWN -> {
                                        pressed = true
                                        vibrateIfAllowed(ctrl)
                                        if (ctrl.isToggle && ctrl.type in listOf(
                                                ControlType.KEY,
                                                ControlType.MOUSE_LEFT,
                                                ControlType.MOUSE_RIGHT,
                                                ControlType.MOUSE_MIDDLE
                                            )
                                        ) {
                                            val next = !(toggledStates[ctrl.id] == true)
                                            toggledStates[ctrl.id] = next
                                            dispatchControlState(ctrl, next, session)
                                        } else {
                                            dispatchControlState(ctrl, true, session)
                                        }
                                        true
                                    }
                                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                        pressed = false
                                        if (!ctrl.isToggle) {
                                            dispatchControlState(ctrl, false, session)
                                        }
                                        true
                                    }
                                    else -> true
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ctrl.label,
                            color = if (active) Color(0xFF041016) else Color.White.copy(alpha = (alpha + 0.35f).coerceAtMost(1f)),
                            fontSize = if (ctrl.label.length > 4) 10.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private fun dispatchControlState(ctrl: OverlayControl, down: Boolean, session: VmSessionManager) {
    when (ctrl.type) {
        ControlType.KEY -> ctrl.keys.forEach { session.sendKey(it, down) }
        ControlType.COMBO -> if (down) session.sendCombo(ctrl.keys)
        ControlType.MOUSE_LEFT -> session.setMouseButton(1, down)
        ControlType.MOUSE_MIDDLE -> session.setMouseButton(2, down)
        ControlType.MOUSE_RIGHT -> session.setMouseButton(4, down)
        ControlType.SCROLL_UP -> if (down) session.scrollWheel(true)
        ControlType.SCROLL_DOWN -> if (down) session.scrollWheel(false)
        else -> Unit
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun VirtualDpadControl(
    control: OverlayControl,
    alpha: Float,
    accent: Color,
    session: VmSessionManager,
    onHaptic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keys = remember(control.id, control.type, control.keys) {
        if (control.keys.size == 4) {
            control.keys // [up, left, down, right]
        } else if (control.type == ControlType.DPAD_ARROWS) {
            listOf("up", "left", "down", "right")
        } else {
            listOf("w", "a", "s", "d")
        }
    }

    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var activeDirs by remember { mutableStateOf(setOf<Int>()) } // 0=up,1=left,2=down,3=right

    fun updateDirections(newDirs: Set<Int>) {
        if (newDirs == activeDirs) return
        // Release old keys no longer active
        activeDirs.forEach { idx ->
            if (idx !in newDirs) session.sendKey(keys[idx], false)
        }
        // Press newly active keys
        newDirs.forEach { idx ->
            if (idx !in activeDirs) session.sendKey(keys[idx], true)
        }
        if (newDirs.size > activeDirs.size) onHaptic()
        activeDirs = newDirs
    }

    DisposableEffect(control.id) {
        onDispose {
            activeDirs.forEach { session.sendKey(keys[it], false) }
        }
    }

    Box(modifier = modifier) {
        var boxW by remember { mutableStateOf(1f) }
        var boxH by remember { mutableStateOf(1f) }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInteropFilter { ev ->
                    val w = boxW.coerceAtLeast(1f)
                    val h = boxH.coerceAtLeast(1f)
                    val cx = w / 2f
                    val cy = h / 2f
                    val maxRadius = minOf(w, h) * 0.36f
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            val dx = ev.x - cx
                            val dy = ev.y - cy
                            val dist = hypot(dx, dy)
                            val clamped = if (dist > maxRadius && dist > 0f) {
                                Offset(dx / dist * maxRadius, dy / dist * maxRadius)
                            } else {
                                Offset(dx, dy)
                            }
                            knobOffset = clamped
                            val normX = dx / maxRadius
                            val normY = dy / maxRadius
                            val deadzone = 0.25f
                            val dirs = buildSet {
                                if (normY < -deadzone) add(0)
                                if (normX < -deadzone) add(1)
                                if (normY > deadzone) add(2)
                                if (normX > deadzone) add(3)
                            }
                            updateDirections(dirs)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            knobOffset = Offset.Zero
                            updateDirections(emptySet())
                            true
                        }
                        else -> true
                    }
                }
        ) {
            boxW = size.width
            boxH = size.height
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 4f

            // Outer translucent ring
            drawCircle(
                color = Color(0xFF0A0E17).copy(alpha = (alpha * 0.65f).coerceIn(0.15f, 0.7f)),
                radius = radius,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = (alpha + 0.12f).coerceAtMost(0.95f)),
                radius = radius,
                center = center,
                style = Stroke(width = 3f)
            )

            // Cardinal directional ticks
            val dirsOffset = listOf(
                0 to Offset(center.x, center.y - radius * 0.62f),
                1 to Offset(center.x - radius * 0.62f, center.y),
                2 to Offset(center.x, center.y + radius * 0.62f),
                3 to Offset(center.x + radius * 0.62f, center.y)
            )
            dirsOffset.forEach { (idx, pos) ->
                val active = idx in activeDirs
                drawCircle(
                    color = if (active) accent else accent.copy(alpha = alpha * 0.4f),
                    radius = if (active) 9f else 5f,
                    center = pos
                )
            }

            // Inner thumb knob
            val knobPos = Offset(center.x + knobOffset.x, center.y + knobOffset.y)
            drawCircle(
                color = accent.copy(alpha = if (activeDirs.isNotEmpty()) 0.75f else alpha * 0.42f),
                radius = radius * 0.36f,
                center = knobPos
            )
            drawCircle(
                color = Color.White.copy(alpha = (alpha + 0.2f).coerceAtMost(0.95f)),
                radius = radius * 0.36f,
                center = knobPos,
                style = Stroke(width = 2.5f)
            )
        }
    }
}
