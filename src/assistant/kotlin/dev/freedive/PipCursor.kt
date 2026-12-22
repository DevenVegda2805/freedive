package dev.freedive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal class PipCursor(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val maxBend = 72f * dp
    private val drop = PipDrop(resources)
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = 0xFF8869EB.toInt()
    }
    private val easing = PathInterpolator(0.28f, 0.08f, 0.24f, 1f)
    private var flight: ValueAnimator? = null
    private val tip = PointF()
    private val tail = Array(9) { PointF() }
    private var tilt = 0f
    private var pulse = 0f
    private var pointingSince: Long? = null
    private var stillFrame: Choreographer.FrameCallback? = null
    private var holding = false
    private var dragging = false
    private val destination = PointF()
    private val contactRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * dp
        color = 0xFF8154EC.toInt()
    }
    private var pointAbove = false
    private val dismiss = Runnable { clear() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }

    // Only the moving tip, its trail and the contact ripple need a transparent surface.
    fun window(area: Rect, from: PointF, to: PointF, swipe: PointF?, animate: Boolean): Rect {
        val path = RectF(to.x, to.y, to.x, to.y)
        if (animate) path.union(from.x, from.y)
        if (swipe != null) path.union(to.x + swipe.x, to.y + swipe.y)
        val margin = 48f * dp + if (animate) maxBend / 2 else 0f
        path.inset(-margin, -margin)
        return Rect().apply {
            path.roundOut(this)
            if (!intersect(0, 0, area.width(), area.height())) set(0, 0, area.width(), area.height())
        }
    }

    fun fly(
        from: PointF,
        to: PointF,
        swipe: PointF? = null,
        indicate: Boolean = false,
        above: Boolean = false,
        hold: Boolean = false,
        drag: Boolean = false,
        animate: Boolean = ValueAnimator.areAnimatorsEnabled(),
        arrived: () -> Unit
    ) {
        clear()
        pointAbove = above
        holding = hold
        dragging = drag && swipe != null
        if (swipe != null) destination.set(to.x + swipe.x, to.y + swipe.y)
        if (!animate) {
            tip.set(to)
            tail.forEach { it.set(to) }
            tilt = 0f
            pulse = 0.22f
            if (indicate) pointingSince = SystemClock.uptimeMillis()
            visibility = VISIBLE
            alpha = 1f
            invalidate()
            val frame = Choreographer.FrameCallback {
                stillFrame = null
                postDelayed(dismiss, if (indicate) 5_000L else 440L)
                arrived()
            }
            stillFrame = frame
            Choreographer.getInstance().postFrameCallback(frame)
            return
        }
        val dx = to.x - from.x
        val dy = to.y - from.y
        val distance = hypot(dx, dy)
        val bend = minOf(distance * 0.24f, maxBend) / distance.coerceAtLeast(1f)
        val midX = from.x + dx / 2f
        val midY = from.y + dy / 2f
        var bendX = dy * bend
        var bendY = -dx * bend
        var fitted = false
        // Dispatch at contact. The tap ripple can finish while the app responds.
        val durationMs = (72 + distance / dp * 0.11f).toLong().coerceAtMost(148)
        val linger = when {
            holding -> 540L
            swipe != null -> 380L
            else -> 410L
        }
        fun position(time: Float, point: PointF) {
            val t = easing.getInterpolation((time / durationMs).coerceIn(0f, 1f))
            val arc = 2f * t * (1 - t)
            point.set(from.x + dx * t + bendX * arc, from.y + dy * t + bendY * arc)
            if (swipe != null && time > durationMs) {
                val progress = ((time - durationMs) / 300f).coerceIn(0f, 1f)
                val slide = if (dragging) easing.getInterpolation(progress) else progress
                point.offset(swipe.x * slide, swipe.y * slide)
            }
        }
        var reached = false
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs + linger
            interpolator = null
            addUpdateListener { animator ->
                if (flight !== animator) return@addUpdateListener
                // A resized overlay can still report the last flight's dimensions.
                if (!fitted) {
                    val maxX = (layoutParams?.width?.takeIf { it > 0 } ?: width).toFloat()
                    val maxY = (layoutParams?.height?.takeIf { it > 0 } ?: height).toFloat()
                    if (maxX > 0 && maxY > 0) {
                        val inside = midX + bendX in 0f..maxX && midY + bendY in 0f..maxY
                        val direction = if (inside) 1f else -1f
                        bendX = (midX + bendX * direction).coerceIn(0f, maxX) - midX
                        bendY = (midY + bendY * direction).coerceIn(0f, maxY) - midY
                        fitted = true
                    }
                }
                val time = animator.animatedFraction * duration
                val contact = !reached && time >= durationMs
                val visibleTime = if (contact) durationMs.toFloat() else time
                position(visibleTime, tip)
                tail.forEachIndexed { i, point -> position(visibleTime - (tail.size - i) * 2.5f, point) }
                pulse = ((time - durationMs) / linger).coerceIn(0f, 1f)
                tilt = ((tip.x - tail.first().x) / dp * 0.12f).coerceIn(-10f, 10f)
                alpha = minOf(1f, time / 32f, (1f - pulse) * 3).coerceAtLeast(0f)
                invalidate()
                if (contact) {
                    reached = true
                    if (indicate) {
                        flight = null
                        animator.cancel()
                        pointingSince = SystemClock.uptimeMillis()
                        alpha = 1f
                        tilt = 0f
                        postDelayed(dismiss, 5_000L)
                    }
                    arrived()
                }
                if (animator.animatedFraction == 1f && flight === animator && !animator.isPaused) {
                    flight = null
                    visibility = GONE
                }
            }
        }
        flight = animator
        visibility = VISIBLE
        animator.start()
    }

    // A screen check can outlast the slide. Stay at the source until Android accepts it.
    fun waitAtContact() {
        removeCallbacks(dismiss)
        flight?.pause()
    }

    fun dispatched() {
        flight?.resume() ?: postDelayed(dismiss, 440L)
    }

    fun clear() {
        removeCallbacks(dismiss)
        stillFrame?.let { Choreographer.getInstance().removeFrameCallback(it) }
        stillFrame = null
        pointingSince = null
        val pending = flight
        flight = null
        pending?.cancel()
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        pointingSince?.let { start ->
            val elapsed = SystemClock.uptimeMillis() - start
            // Let the first pulse settle while the point stays visible.
            val ring = if (ValueAnimator.areAnimatorsEnabled() && elapsed < 1_675L) {
                postInvalidateOnAnimation()
                elapsed % 1_250L / 1_250f
            } else 0.34f
            drop.draw(canvas, tip.x, tip.y, scale = 1.24f, pulse = ring, preferAbove = pointAbove)
            return
        }
        tail.forEachIndexed { i, p ->
            val next = tail.getOrNull(i + 1) ?: tip
            val t = (i + 1f) / tail.size
            trail.strokeWidth = (0.5f + 2f * t) * dp
            trail.alpha = (112f * t * t).roundToInt()
            canvas.drawLine(p.x, p.y, next.x, next.y, trail)
        }
        if (dragging) {
            contactRing.alpha = 140
            canvas.drawCircle(destination.x, destination.y, 12f * dp, contactRing)
            canvas.drawLine(tip.x, tip.y, destination.x, destination.y, contactRing)
        }
        if (holding && pulse > 0f) {
            contactRing.alpha = 220
            val radius = 14f * dp
            canvas.drawArc(tip.x - radius, tip.y - radius, tip.x + radius, tip.y + radius,
                -90f, 360f * (pulse * 1.5f).coerceAtMost(1f), false, contactRing)
        }
        val press = if ((holding || dragging) && pulse in 0.01f..0.8f) 1f
            else sin((pulse * 2.5f).coerceIn(0f, 1f) * Math.PI).toFloat()
        drop.draw(canvas, tip.x, tip.y, 1f - 0.1f * press, tilt, pulse)
    }
}
