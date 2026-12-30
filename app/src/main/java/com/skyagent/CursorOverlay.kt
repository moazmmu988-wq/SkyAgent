package com.skyagent

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** A click-through pointer that glides to each target and ripples when it taps. */
class CursorOverlay(service: AccessibilityService) : View(service) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val dp = resources.displayMetrics.density
    private var shown = false
    private var cx = resources.displayMetrics.widthPixels / 2f
    private var cy = resources.displayMetrics.heightPixels / 2f
    private var ripple = 1f // 1 means hidden
    private var scale = 1f
    private val origin = IntArray(2)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6 * dp, 0f, 3 * dp, 0x66000000)
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * dp
        strokeJoin = Paint.Join.ROUND
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2563EB.toInt() }

    // Arrow shape with its tip at (0, 0)
    private val arrow = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, 26 * dp)
        lineTo(6.5f * dp, 20 * dp)
        lineTo(11 * dp, 30 * dp)
        lineTo(15.5f * dp, 28 * dp)
        lineTo(11 * dp, 18.5f * dp)
        lineTo(19 * dp, 18 * dp)
        close()
    }

    fun show() {
        if (shown) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(this, params)
        shown = true
    }

    fun hide() {
        if (!shown) return
        wm.removeView(this)
        shown = false
    }

    /** Glides along a gentle curve. A drag is a straight line at constant speed. */
    suspend fun moveTo(tx: Float, ty: Float, drag: Boolean = false, ms: Long = 0) {
        show()
        val sx = cx
        val sy = cy
        val bend = if (drag) 0f else 0.18f
        val mx = (sx + tx) / 2 - (ty - sy) * bend
        val my = (sy + ty) / 2 + (tx - sx) * bend
        val time = if (ms > 0) ms else (250 + hypot(tx - sx, ty - sy) / dp).toLong().coerceAtMost(800)
        val curve = if (drag) LinearInterpolator() else PathInterpolator(0.4f, 0f, 0.2f, 1f)
        tween(time, curve) { t ->
            val u = 1 - t
            cx = u * u * sx + 2 * u * t * mx + t * t * tx
            cy = u * u * sy + 2 * u * t * my + t * t * ty
        }
    }

    /** Presses the pointer in and sends out a ripple. */
    suspend fun tap() {
        show()
        tween(380, LinearInterpolator()) { t ->
            ripple = t
            scale = 1f - 0.25f * sin(PI * t).toFloat()
        }
    }

    private suspend fun tween(ms: Long, curve: TimeInterpolator, frame: (Float) -> Unit) {
        suspendCancellableCoroutine<Unit> { done ->
            val animator = ValueAnimator.ofFloat(0f, 1f)
            animator.duration = ms
            animator.interpolator = curve
            animator.addUpdateListener {
                frame(it.animatedValue as Float)
                invalidate()
            }
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (done.isActive) done.resume(Unit)
                }
            })
            done.invokeOnCancellation { animator.cancel() }
            animator.start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        val px = cx - origin[0]
        val py = cy - origin[1]
        if (ripple < 1f) {
            ring.alpha = ((1f - ripple) * 170).toInt()
            canvas.drawCircle(px, py, (8 + 34 * ripple) * dp, ring)
        }
        canvas.save()
        canvas.translate(px, py)
        canvas.scale(scale, scale)
        canvas.drawPath(arrow, fill)
        canvas.drawPath(arrow, edge)
        canvas.restore()
    }
}
