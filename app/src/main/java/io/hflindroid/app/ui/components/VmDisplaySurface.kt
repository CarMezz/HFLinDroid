package io.hflindroid.app.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.hflindroid.app.data.AppSettings
import io.hflindroid.app.data.DisplayScaling
import io.hflindroid.app.data.MouseMode
import io.hflindroid.app.data.PcKeyMap
import io.hflindroid.app.engine.VmSessionManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@Composable
fun VmDisplaySurface(
    session: VmSessionManager,
    settings: AppSettings,
    mouseMode: MouseMode,
    scaling: DisplayScaling,
    nearestFilter: Boolean,
    modifier: Modifier = Modifier
) {
    val frameVersion by session.rfb.frameVersion.collectAsState()
    val pointerX by session.pointerX.collectAsState()
    val pointerY by session.pointerY.collectAsState()

    val viewRef = remember { arrayOfNulls<FramebufferView>(1) }

    LaunchedEffect(frameVersion, pointerX, pointerY, scaling, nearestFilter, settings.showVirtualCursor) {
        viewRef[0]?.postInvalidateOnAnimation()
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            FramebufferView(ctx, session).also {
                it.settings = settings
                it.mouseMode = mouseMode
                it.scaling = scaling
                it.nearestFilter = nearestFilter
                it.isFocusable = true
                it.isFocusableInTouchMode = true
                viewRef[0] = it
            }
        },
        update = { view ->
            view.settings = settings
            view.mouseMode = mouseMode
            view.scaling = scaling
            view.nearestFilter = nearestFilter
            view.invalidate()
        }
    )
}

private class FramebufferView(
    context: Context,
    private val session: VmSessionManager
) : View(context) {

    var settings: AppSettings = AppSettings()
    var mouseMode: MouseMode = MouseMode.TRACKPAD
    var scaling: DisplayScaling = DisplayScaling.FIT
    var nearestFilter: Boolean = false

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cursorStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val cursorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EEFFFFFF")
        style = Paint.Style.FILL
    }
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val arrowPath = Path()

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var primaryId = -1
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastTapTime = 0L
    private var movedBeyondSlop = false
    private var draggingLeft = false
    private var twoFingerScrolling = false
    private var lastScrollY = 0f
    private var scrollAccum = 0f
    private var longPressTriggered = false
    private val longPressRunnable = Runnable {
        if (!movedBeyondSlop && mouseMode == MouseMode.DIRECT_TOUCH) {
            longPressTriggered = true
            session.clickMouseButton(4) // Right-click
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        bmpPaint.isFilterBitmap = !nearestFilter

        session.rfb.snapshotBitmap { bmp, fbW, fbH, richCursor, hotX, hotY ->
            if (bmp == null || bmp.isRecycled || fbW <= 0 || fbH <= 0) return@snapshotBitmap
            computeDstRect(fbW, fbH)
            srcRect.set(0, 0, fbW, fbH)
            canvas.drawBitmap(bmp, srcRect, dstRect, bmpPaint)

            // Draw virtual or guest rich cursor
            val px = session.pointerX.value
            val py = session.pointerY.value
            val sx = dstRect.left + (px / fbW.toFloat()) * dstRect.width()
            val sy = dstRect.top + (py / fbH.toFloat()) * dstRect.height()

            if (richCursor != null && !richCursor.isRecycled) {
                val scaleX = dstRect.width() / fbW.toFloat()
                val scaleY = dstRect.height() / fbH.toFloat()
                val cx = sx - hotX * scaleX
                val cy = sy - hotY * scaleY
                val cDst = RectF(cx, cy, cx + richCursor.width * scaleX, cy + richCursor.height * scaleY)
                canvas.drawBitmap(richCursor, null, cDst, bmpPaint)
            } else if (settings.showVirtualCursor) {
                arrowPath.reset()
                arrowPath.moveTo(sx, sy)
                arrowPath.lineTo(sx, sy + 24f)
                arrowPath.lineTo(sx + 7f, sy + 18f)
                arrowPath.lineTo(sx + 16f, sy + 18f)
                arrowPath.close()
                canvas.drawPath(arrowPath, cursorFill)
                canvas.drawPath(arrowPath, cursorStroke)
            }
        }
    }

    private fun computeDstRect(fbW: Int, fbH: Int) {
        val vw = width.toFloat().coerceAtLeast(1f)
        val vh = height.toFloat().coerceAtLeast(1f)
        when (scaling) {
            DisplayScaling.STRETCH -> dstRect.set(0f, 0f, vw, vh)
            DisplayScaling.FILL -> {
                val scale = max(vw / fbW, vh / fbH)
                val dw = fbW * scale
                val dh = fbH * scale
                dstRect.set((vw - dw) / 2f, (vh - dh) / 2f, (vw + dw) / 2f, (vh + dh) / 2f)
            }
            DisplayScaling.INTEGER -> {
                val intScale = max(1, min((vw / fbW).toInt(), (vh / fbH).toInt())).toFloat()
                val dw = fbW * intScale
                val dh = fbH * intScale
                dstRect.set((vw - dw) / 2f, (vh - dh) / 2f, (vw + dw) / 2f, (vh + dh) / 2f)
            }
            DisplayScaling.FIT -> {
                val scale = min(vw / fbW, vh / fbH)
                val dw = fbW * scale
                val dh = fbH * scale
                dstRect.set((vw - dw) / 2f, (vh - dh) / 2f, (vw + dw) / 2f, (vh + dh) / 2f)
            }
        }
    }

    private fun viewToFramebuffer(vx: Float, vy: Float): Pair<Float, Float> {
        val (fbW, fbH) = session.rfb.desktopSize.value
        if (fbW <= 0 || fbH <= 0 || dstRect.width() <= 0f || dstRect.height() <= 0f) {
            return 0f to 0f
        }
        val fx = ((vx - dstRect.left) / dstRect.width()).coerceIn(0f, 1f) * (fbW - 1)
        val fy = ((vy - dstRect.top) / dstRect.height()).coerceIn(0f, 1f) * (fbH - 1)
        return fx to fy
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Hardware mouse connected via OTG/Bluetooth
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            val (fx, fy) = viewToFramebuffer(event.x, event.y)
            session.movePointerAbsolute(fx, fy)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (event.buttonState and MotionEvent.BUTTON_PRIMARY != 0) session.setMouseButton(1, true)
                    if (event.buttonState and MotionEvent.BUTTON_TERTIARY != 0) session.setMouseButton(2, true)
                    if (event.buttonState and MotionEvent.BUTTON_SECONDARY != 0) session.setMouseButton(4, true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    session.setMouseButton(1, false)
                    session.setMouseButton(2, false)
                    session.setMouseButton(4, false)
                }
            }
            return true
        }

        // In split gaming mode, ignore left 30% touches so D-pad doesn't fight camera aim
        if (mouseMode == MouseMode.SPLIT_GAMING && event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (event.x < width * 0.3f) return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                primaryId = event.getPointerId(0)
                lastX = event.x
                lastY = event.y
                downX = event.x
                downY = event.y
                downTime = System.currentTimeMillis()
                movedBeyondSlop = false
                twoFingerScrolling = false
                longPressTriggered = false

                if (mouseMode == MouseMode.DIRECT_TOUCH) {
                    val (fx, fy) = viewToFramebuffer(event.x, event.y)
                    session.movePointerAbsolute(fx, fy)
                    session.setMouseButton(1, true)
                    postDelayed(longPressRunnable, 480L)
                } else if (downTime - lastTapTime < 260L) {
                    // Double-tap-and-hold drags with LMB
                    draggingLeft = true
                    session.setMouseButton(1, true)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(longPressRunnable)
                if (event.pointerCount == 2) {
                    twoFingerScrolling = true
                    lastScrollY = (event.getY(0) + event.getY(1)) / 2f
                    scrollAccum = 0f
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (twoFingerScrolling && event.pointerCount >= 2) {
                    val avgY = (event.getY(0) + event.getY(1)) / 2f
                    val dy = avgY - lastScrollY
                    lastScrollY = avgY
                    val dir = if (settings.naturalScroll) dy else -dy
                    scrollAccum += dir * settings.scrollSpeed
                    val step = 28f
                    while (abs(scrollAccum) >= step) {
                        session.scrollWheel(scrollAccum > 0f)
                        scrollAccum -= if (scrollAccum > 0f) step else -step
                    }
                    return true
                }
                val idx = event.findPointerIndex(primaryId)
                if (idx < 0) return true
                val x = event.getX(idx)
                val y = event.getY(idx)
                val totalDist = hypot(x - downX, y - downY)
                if (totalDist > touchSlop) {
                    movedBeyondSlop = true
                    removeCallbacks(longPressRunnable)
                }

                if (mouseMode == MouseMode.DIRECT_TOUCH) {
                    val (fx, fy) = viewToFramebuffer(x, y)
                    session.movePointerAbsolute(fx, fy)
                } else {
                    var dx = x - lastX
                    var dy = y - lastY
                    val speed = hypot(dx, dy)
                    val accel = if (settings.mouseAcceleration) (1f + (speed / 28f).coerceAtMost(1.8f)) else 1f
                    dx *= settings.mouseSensitivity * accel
                    dy *= settings.mouseSensitivity * accel
                    if (settings.invertMouseY) dy = -dy
                    session.movePointerRelative(dx, dy)
                }
                lastX = x
                lastY = y
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (twoFingerScrolling && event.pointerCount == 2) {
                    val elapsed = System.currentTimeMillis() - downTime
                    if (elapsed < 220L && abs(scrollAccum) < 12f) {
                        // Two-finger tap = right click
                        session.clickMouseButton(4)
                    }
                    twoFingerScrolling = false
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                val elapsed = System.currentTimeMillis() - downTime
                if (mouseMode == MouseMode.DIRECT_TOUCH) {
                    session.setMouseButton(1, false)
                } else {
                    if (draggingLeft) {
                        session.setMouseButton(1, false)
                        draggingLeft = false
                    } else if (!movedBeyondSlop && elapsed < 240L && settings.tapToClick && !twoFingerScrolling && !longPressTriggered) {
                        session.clickMouseButton(1)
                        lastTapTime = System.currentTimeMillis()
                    }
                }
                primaryId = -1
                twoFingerScrolling = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_MOVE -> {
                    val (fx, fy) = viewToFramebuffer(event.x, event.y)
                    session.movePointerAbsolute(fx, fy)
                    return true
                }
                MotionEvent.ACTION_SCROLL -> {
                    val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    if (vScroll != 0f) session.scrollWheel(vScroll > 0f)
                    return true
                }
            }
        }
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val rx = event.getAxisValue(MotionEvent.AXIS_Z)
            val ry = event.getAxisValue(MotionEvent.AXIS_RZ)
            if (abs(rx) > 0.15f || abs(ry) > 0.15f) {
                session.movePointerRelative(rx * 18f * settings.mouseSensitivity, ry * 18f * settings.mouseSensitivity)
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val sym = PcKeyMap.androidKeyCodeToKeysym(keyCode) ?: return super.onKeyDown(keyCode, event)
        session.sendKeysym(sym, true)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val sym = PcKeyMap.androidKeyCodeToKeysym(keyCode) ?: return super.onKeyUp(keyCode, event)
        session.sendKeysym(sym, false)
        return true
    }
}
