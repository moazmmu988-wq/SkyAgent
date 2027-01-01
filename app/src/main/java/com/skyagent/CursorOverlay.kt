package com.skyagent

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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

    // The cursor is a travelling object, not a pointer: a bead with a trail that becomes
    // the thing it is about to press.
    private val bead = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
        color = 0xFFFF7858.toInt()
    }
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1AFF7858 }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * dp
        color = Theme.HOT
    }

    /** Where the bead is becoming: the target's box, grown by 12dp, at its own corner radius. */
    private var target: RectF? = null
    private var targetRadius = 0f
    private var morph = 0f
    private val trail = ArrayDeque<FloatArray>()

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
            trail.addLast(floatArrayOf(cx, cy))
            while (trail.size > 6) trail.removeFirst()
        }
    }

    /** Becomes the target: the box it is about to press, at the target's own corner radius. */
    suspend fun morphTo(box: RectF?, radius: Float) {
        show()
        target = box
        targetRadius = radius
        tween(180, PathInterpolator(0.2f, 0.8f, 0.2f, 1f)) { t -> morph = t }
    }

    /** Presses: a small squash and a ripple, then back to a bead. */
    suspend fun tap() {
        show()
        tween(300, LinearInterpolator()) { t ->
            ripple = t
            scale = 1f - 0.09f * sin(PI * t).toFloat()
        }
        ripple = 1f
        if (target != null) tween(160, LinearInterpolator()) { t -> morph = 1f - t }
        target = null
        invalidate()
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

        if (morph > 0f) {
            val box = target
            if (box != null) {
                val left = box.left - origin[0]
                val top = box.top - origin[1]
                val r = RectF(left, top, left + box.width(), top + box.height())
                // Cross-fade in: the bead becomes a glass rim around the thing it will press,
                // so the target stays readable underneath.
                glass.alpha = (morph * 26).toInt()
                canvas.drawRoundRect(r, targetRadius, targetRadius, glass)
                rim.alpha = (morph * 255).toInt()
                canvas.drawRoundRect(r, targetRadius, targetRadius, rim)
            }
        }
        if (morph < 0.6f) {
            // Trail: the same bead, slower and softer, fading to nothing at the far end.
            var i = 0
            for (p in trail) {
                val age = (i + 1f) / (trail.size + 1f)
                trailPaint.shader = RadialGradient(
                    p[0] - origin[0], p[1] - origin[1], 9 * dp * (0.6f + age),
                    intArrayOf(((0.28f * age) * 255).toInt() shl 24 or 0xFF5F38.toInt(), 0x00000000),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(p[0] - origin[0], p[1] - origin[1], 9 * dp * (0.6f + age), trailPaint)
                i++
            }
            val fade = 1f - morph / 0.6f
            glow.alpha = (150 * fade).toInt()
            glow.shader = RadialGradient(
                px, py, 20 * dp,
                intArrayOf(0x99FF3C13.toInt(), 0x00FF3C13), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, 20 * dp, glow)
            bead.alpha = (255 * fade).toInt()
            bead.shader = RadialGradient(
                px, py, 9 * dp,
                intArrayOf(0xFFFFE6DA.toInt(), 0xFFFF9273.toInt(), 0xFFFF5F38.toInt(), 0xFFFF3C13.toInt()),
                floatArrayOf(0f, 0.42f, 0.72f, 1f), Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.translate(px, py)
            canvas.scale(scale * 1.025f, scale * 0.91f)
            canvas.drawCircle(0f, 0f, 9 * dp, bead)
            canvas.restore()
        }
        if (ripple < 1f) {
            ripplePaint.alpha = ((1f - ripple) * 200).toInt()
            val centre = target ?: return
            val cxp = (centre.left + centre.right) / 2 - origin[0]
            val cyp = (centre.top + centre.bottom) / 2 - origin[1]
            canvas.drawCircle(cxp, cyp, (18 + 30 * ripple) * dp, ripplePaint)
        }
    }
}
