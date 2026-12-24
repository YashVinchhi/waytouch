package com.yash.remotecontrol

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Precision hardware-console trackpad surface with dot-matrix grid, corner reticles,
 * glowing touch cursor, motion trail, tap-to-click, and two-finger scroll / right-click.
 */
class TrackpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onTouchStart()
        fun onMove(dx: Int, dy: Int)
        fun onScroll(delta: Int)
        fun onTapClick()
        fun onTwoFingerTap()
    }

    private data class TrailPoint(val x: Float, val y: Float, var alpha: Float)

    var listener: Listener? = null

    private val trail = ArrayList<TrailPoint>(32)
    private var activeX = -1f
    private var activeY = -1f
    private var secondX = -1f
    private var secondY = -1f
    private var isTouching = false
    private var pointerCount = 0
    private var glowRadius = 0f

    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var maxPointers = 0
    private var totalMoved = 0f
    private var scrollAccum = 0f

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1694A3B8
        style = Paint.Style.FILL
    }

    private val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x4438BDF8
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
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
        color = 0x8838BDF8.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val scrollRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8810B981.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pointerCount = event.pointerCount
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isTouching = true
                maxPointers = 1
                totalMoved = 0f
                scrollAccum = 0f
                downTime = System.currentTimeMillis()
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                activeX = event.x
                activeY = event.y
                glowRadius = 96f
                trail.clear()
                trail.add(TrailPoint(activeX, activeY, 1f))
                listener?.onTouchStart()
                invalidate()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = max(maxPointers, event.pointerCount)
                if (event.pointerCount >= 2) {
                    lastY = (event.getY(0) + event.getY(1)) / 2f
                    secondX = event.getX(1)
                    secondY = event.getY(1)
                }
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val midY = (event.getY(0) + event.getY(1)) / 2f
                    activeX = event.getX(0)
                    activeY = event.getY(0)
                    secondX = event.getX(1)
                    secondY = event.getY(1)
                    val dy = midY - lastY
                    lastY = midY
                    totalMoved += abs(dy)
                    scrollAccum += dy
                    val step = (scrollAccum / 28f).toInt()
                    if (step != 0) {
                        scrollAccum -= step * 28f
                        listener?.onScroll(-step)
                    }
                } else {
                    activeX = event.x
                    activeY = event.y
                    val rawDx = event.x - lastX
                    val rawDy = event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    totalMoved += abs(rawDx) + abs(rawDy)
                    val dx = (rawDx * 1.45f).roundToInt().coerceIn(-127, 127)
                    val dy = (rawDy * 1.45f).roundToInt().coerceIn(-127, 127)
                    if (dx != 0 || dy != 0) {
                        listener?.onMove(dx, dy)
                    }
                    trail.add(TrailPoint(activeX, activeY, 1f))
                    if (trail.size > 24) trail.removeAt(0)
                }
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                val elapsed = System.currentTimeMillis() - downTime
                if (elapsed < 200L && totalMoved < 24f) {
                    if (maxPointers >= 2) {
                        listener?.onTwoFingerTap()
                    } else {
                        listener?.onTapClick()
                    }
                }
                isTouching = false
                pointerCount = 0
                invalidate()
            }

            MotionEvent.ACTION_CANCEL -> {
                isTouching = false
                pointerCount = 0
                invalidate()
            }
        }
        return true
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

        // Precision corner reticle marks
        val pad = 28f
        val arm = 18f
        val w = width.toFloat()
        val h = height.toFloat()
        if (w > pad * 2 && h > pad * 2) {
            // Top-left
            canvas.drawLine(pad, pad, pad + arm, pad, reticlePaint)
            canvas.drawLine(pad, pad, pad, pad + arm, reticlePaint)
            // Top-right
            canvas.drawLine(w - pad, pad, w - pad - arm, pad, reticlePaint)
            canvas.drawLine(w - pad, pad, w - pad, pad + arm, reticlePaint)
            // Bottom-left
            canvas.drawLine(pad, h - pad, pad + arm, h - pad, reticlePaint)
            canvas.drawLine(pad, h - pad, pad, h - pad - arm, reticlePaint)
            // Bottom-right
            canvas.drawLine(w - pad, h - pad, w - pad - arm, h - pad, reticlePaint)
            canvas.drawLine(w - pad, h - pad, w - pad, h - pad - arm, reticlePaint)
        }

        // Fading motion trail
        if (trail.size > 1) {
            for (i in 1 until trail.size) {
                val p0 = trail[i - 1]
                val p1 = trail[i]
                val a = (p1.alpha * 170).toInt().coerceIn(0, 255)
                trailPaint.color = (a shl 24) or 0x0038BDF8
                trailPaint.strokeWidth = max(2f, 7.5f * p1.alpha)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, trailPaint)
            }
        }

        // Active touch glow & cursor ring
        if (isTouching && activeX >= 0f && activeY >= 0f) {
            val isScroll = pointerCount >= 2
            val glowColor = if (isScroll) 0x4410B981 else 0x4D38BDF8
            val clearColor = if (isScroll) 0x0010B981 else 0x0038BDF8
            glowPaint.shader = RadialGradient(
                activeX, activeY, glowRadius,
                intArrayOf(glowColor, clearColor),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(activeX, activeY, glowRadius, glowPaint)
            canvas.drawCircle(activeX, activeY, 22f, if (isScroll) scrollRingPaint else ringPaint)

            if (isScroll && secondX >= 0f && secondY >= 0f) {
                canvas.drawCircle(secondX, secondY, 22f, scrollRingPaint)
            }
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
