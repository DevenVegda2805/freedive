package dev.freedive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class MantaCursor(context: Context) : View(context) {
    private val arrow = requireNotNull(context.getDrawable(R.drawable.manta_pointer))
    private val dp = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * dp
    }
    private val easing = PathInterpolator(0.24f, 0.08f, 0.2f, 1f)
    private var flight: ValueAnimator? = null
    private val tip = PointF()
    private var pulse = 0f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        arrow.setBounds(0, 0, (26 * dp).roundToInt(), (31 * dp).roundToInt())
    }

    fun fly(from: PointF, to: PointF, swipe: PointF? = null, arrived: () -> Unit) {
        clear()
        visibility = VISIBLE
        val dx = to.x - from.x
        val dy = to.y - from.y
        val distance = hypot(dx, dy)
        val bend = minOf(distance * 0.12f, 36 * dp)
        val durationMs = (340 + distance / dp * 0.55f).toLong().coerceAtMost(720)
        val tail = if (swipe == null) 390L else 510L
        var reached = false
        flight = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs + tail
            interpolator = null
            addUpdateListener { animator ->
                val time = animator.animatedFraction * duration
                val t = easing.getInterpolation((time / durationMs).coerceIn(0f, 1f))
                val arc = 4 * bend * t * (1 - t) / distance.coerceAtLeast(1f)
                tip.set(from.x + dx * t + dy * arc, from.y + dy * t - dx * arc)
                pulse = ((time - durationMs) / tail).coerceIn(0f, 1f)
                if (swipe != null && pulse > 0f) {
                    val slide = easing.getInterpolation(pulse)
                    tip.offset(swipe.x * slide, swipe.y * slide)
                }
                alpha = minOf(1f, 5 * animator.animatedFraction, (1f - pulse) * 3)
                invalidate()
                if (!reached && time >= durationMs) {
                    reached = true
                    arrived()
                }
            }
            start()
        }
    }

    fun clear() {
        flight?.cancel()
        flight = null
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (pulse > 0f) {
            ring.color = 0xFF42E7DB.toInt()
            ring.alpha = (220 * (1 - pulse)).roundToInt()
            canvas.drawCircle(tip.x, tip.y, (5 + 20 * pulse) * dp, ring)
        }
        canvas.save()
        canvas.translate(tip.x, tip.y)
        if (tip.x > width - arrow.bounds.width()) canvas.scale(-1f, 1f)
        if (tip.y > height - arrow.bounds.height()) canvas.scale(1f, -1f)
        canvas.translate(-4 * dp, -4 * dp)
        arrow.draw(canvas)
        canvas.restore()
    }
}
