package com.yash.remotecontrol

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max

/**
 * Custom trackpad surface with a subtle dot-matrix texture, glowing touch cursor,
 * and fading motion trail for immediate tactile-visual feedback.
 */
class TrackpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class TrailPoint(val x: Float, val y: Float, var alpha: Float)

    private val trail = ArrayList<TrailPoint>(32)
    private var activeX = -1f
    private var activeY = -1f
    private var isTouching = false
    private var glowRadius = 0f

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x18FFFFFF
        style = Paint.Style.FILL
    }

    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 6f
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x6642A5F5
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    fun onTrackpadTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isTouching = true
                activeX = event.x
                activeY = event.y
                glowRadius = 90f
                trail.clear()
                trail.add(TrailPoint(activeX, activeY, 1f))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                activeX = event.x
                activeY = event.y
                trail.add(TrailPoint(activeX, activeY, 1f))
                if (trail.size > 24) trail.removeAt(0)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTouching = false
                invalidate()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Subtle dot-matrix grid
        val spacing = 48f
        var x = spacing / 2f
        while (x < width) {
            var y = spacing / 2f
            while (y < height) {
                canvas.drawCircle(x, y, 2f, dotPaint)
                y += spacing
            }
            x += spacing
        }

        // Fading motion trail
        if (trail.size > 1) {
            for (i in 1 until trail.size) {
                val p0 = trail[i - 1]
                val p1 = trail[i]
                val a = (p1.alpha * 160).toInt().coerceIn(0, 255)
                trailPaint.color = (a shl 24) or 0x0042A5F5
                trailPaint.strokeWidth = max(2f, 8f * p1.alpha)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, trailPaint)
            }
        }

        // Active touch glow
        if (isTouching && activeX >= 0f && activeY >= 0f) {
            glowPaint.shader = RadialGradient(
                activeX, activeY, glowRadius,
                intArrayOf(0x5542A5F5, 0x0042A5F5),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(activeX, activeY, glowRadius, glowPaint)
            canvas.drawCircle(activeX, activeY, 22f, ringPaint)
        }

        // Decay trail smoothly
        var needsNextFrame = false
        val iter = trail.iterator()
        while (iter.hasNext()) {
            val pt = iter.next()
            pt.alpha -= 0.08f
            if (pt.alpha <= 0f) {
                iter.remove()
            } else {
                needsNextFrame = true
            }
        }
        if (needsNextFrame || isTouching) {
            postInvalidateOnAnimation()
        }
    }
}
