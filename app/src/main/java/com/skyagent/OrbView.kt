package com.skyagent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * The orb: a lit sphere, not a ring with a flat fill. A ring reads as a debug overlay, and
 * that was the whole problem with what we had.
 *
 * The material is drawn from the reference measurements: a vertical five-stop gradient, a
 * specular ellipse upper-left, a dark inner top edge, a warm bottom rim, and a contact
 * shadow offset down-left. No border, no outer glow.
 */
class OrbView(context: Context) : View(context) {

    enum class State { REST, LISTENING, WORKING }

    private val dp = resources.displayMetrics.density
    private var state = State.REST
    private var pulse = 0f
    private var pulseUp = true
    private var lastFrame = 0L

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specular = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topShade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bottomRim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setState(next: State) {
        if (state == next) return
        state = next
        pulse = 0f
        pulseUp = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f
        val cx = width / 2f
        val cy = height / 2f
        val scale = when (state) {
            State.REST -> 1f
            State.LISTENING -> 1.02f + 0.18f * pulse   // 1.02 -> 1.20
            State.WORKING -> 0.74f
        }

        // Contact shadow: offset down-left, grey, gone by 78% of the radius.
        shadow.shader = RadialGradient(
            cx - 7 * dp, cy + 8 * dp, r * 0.78f,
            intArrayOf(0x61B2B2B2, 0x00B2B2B2), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx - 7 * dp, cy + 8 * dp, r, shadow)

        canvas.save()
        canvas.scale(scale, scale, cx, cy)

        // The sphere itself: five stops, top darker, bottom brighter.
        body.shader = LinearGradient(
            cx, cy - r, cx, cy + r,
            Theme.ORB_STOPS, floatArrayOf(0f, 0.20f, 0.46f, 0.72f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, body)

        // Specular highlight: ellipse upper-left, rotated -14 degrees, fading out.
        canvas.save()
        canvas.clipPath(android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) })
        canvas.save()
        canvas.translate(cx - r * 0.24f, cy - r * 0.46f)
        canvas.rotate(-14f)
        canvas.scale(1f, 0.55f)
        specular.shader = RadialGradient(
            0f, 0f, r * 0.60f,
            intArrayOf(0xF9FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.74f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, r * 0.60f, specular)
        canvas.restore()

        // Dark inner shading along the top edge.
        topShade.shader = LinearGradient(
            cx, cy - r, cx, cy - r + 12 * dp,
            intArrayOf(0x80580E00.toInt(), 0x00580E00), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, topShade)

        // Warm rim along the bottom edge.
        bottomRim.shader = LinearGradient(
            cx, cy + r, cx, cy + r - 10 * dp,
            intArrayOf(0x66FF9669, 0x00FF9669), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, bottomRim)

        // Our mark, or none at all. Never their letterform.
        if (Theme.ORB_MARK == Theme.OrbMark.CIRCLE_CUT) {
            cut.color = Color.TRANSPARENT
            cut.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, r * 0.34f, cut)
        }
        canvas.restore()
        canvas.restore()

        if (state == State.LISTENING) step()
    }

    /** 380ms each way, ease-in-out, alternating, while it listens. */
    private fun step() {
        val now = System.currentTimeMillis()
        if (lastFrame == 0L) lastFrame = now
        val dt = (now - lastFrame).coerceAtMost(64L)
        lastFrame = now
        val amount = dt / 380f
        pulse = if (pulseUp) (pulse + amount).coerceAtMost(1f) else (pulse - amount).coerceAtLeast(0f)
        if (pulse >= 1f) pulseUp = false
        if (pulse <= 0f) pulseUp = true
        postInvalidateOnAnimation()
    }
}
