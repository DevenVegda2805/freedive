package dev.freedive

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.view.View
import androidx.core.graphics.withSave
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@SuppressLint("ViewConstructor")
internal class PipInkView(
    context: Context,
    drawing: InkDrawing,
    private val page: RectF,
    private val paper: RectF?,
    private val stop: RectF
) : View(context) {
    private val dp = resources.displayMetrics.density
    private val nib = PipDrop(dp)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backgroundInk = paper?.inkPaper()
    private val placement = Matrix()
    private val dryInk = paper?.let { sheet ->
        val margin = (20f * dp).roundToInt()
        RenderNode("Pip paper").apply {
            setPosition(sheet.left.toInt() - margin, sheet.top.toInt() - margin,
                sheet.right.toInt() + margin, sheet.bottom.toInt() + margin)
            setUseCompositingLayer(true, null)
        }
    }
    private var recorded = -1
    private var playback: ValueAnimator? = null
    var detached: (() -> Unit)? = null
    val covered get() = RectF.intersects(page, stop)
    val lines = drawing.strokes.map { InkLine(it, page) }
    private val starts = LongArray(lines.size)
    private val tip = FloatArray(2)
    private var index = 0
    private var progress = 0f
    private var lift = 0f
    private var fade = 0f
    private var entrance = 0f
    val duration: Long

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
        var time = 170L
        lines.forEachIndexed { i, line ->
            if (i > 0) time += travelTime(i)
            starts[i] = time
            time += line.duration
        }
        duration = time + 300L
    }

    fun play(finished: () -> Unit) {
        cancel()
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = this@PipInkView.duration.coerceAtMost(24_000L)
            interpolator = null
            addUpdateListener {
                if (playback !== it) return@addUpdateListener
                seek((it.animatedFraction * this@PipInkView.duration).toLong())
                if (it.animatedFraction == 1f) {
                    playback = null
                    finished()
                }
            }
        }
        playback = animator
        animator.start()
    }

    fun cancel() {
        val previous = playback
        playback = null
        previous?.cancel()
    }

    override fun onDetachedFromWindow() {
        cancel()
        dryInk?.discardDisplayList()
        detached?.invoke()
        super.onDetachedFromWindow()
    }

    fun gestureBounds(area: Rect) = Rect().also {
        page.roundOut(it)
        it.offset(area.left, area.top)
        // A stroke may reach the last coordinate on either axis.
        it.right++
        it.bottom++
    }

    // A larger Save or Close strip can wrap after the last stroke.
    fun avoid(controls: RectF, fit: () -> RectF?) {
        stop.set(controls)
        if (paper != null) {
            val frame = fit()
            visibility = if (frame == null) INVISIBLE else VISIBLE
            if (frame != null) placement.setRectToRect(paper, frame, Matrix.ScaleToFit.CENTER)
        }
        invalidate()
    }

    fun travelTime(i: Int): Long {
        val previous = lines[i - 1]
        val next = lines[i]
        val gap = hypot(next.startX - previous.endX, next.startY - previous.endY)
        return (72f + gap / dp * 0.88f).toLong().coerceAtMost(240L)
    }

    fun seek(time: Long) {
        val i = lines.indices.firstOrNull { time < starts[it] + lines[it].duration } ?: lines.lastIndex
        val line = lines[i]
        entrance = (time / 170f).coerceIn(0f, 1f)
        fade = ((time - duration + 300L) / 300f).coerceIn(0f, 1f)
        if (time < starts[i] && i > 0) {
            approach(i, 1f - (starts[i] - time).toFloat() / travelTime(i))
        } else {
            val t = ((time - starts[i]).toFloat() / line.duration).coerceIn(0f, 1f)
            // Ease into and out of each line without pausing at every control point.
            touch(i, t - 0.084f * sin(2 * PI * t).toFloat())
        }
    }

    fun approach(i: Int, t: Float) {
        index = i
        progress = 0f
        lift = sin(t * PI).toFloat()
        val previous = lines[i - 1]
        val next = lines[i]
        val f = t * t * (3f - 2f * t)
        tip[0] = previous.endX + (next.startX - previous.endX) * f
        tip[1] = previous.endY + (next.startY - previous.endY) * f - 10f * dp * lift
        invalidate()
    }

    fun touch(i: Int, t: Float) {
        index = i
        progress = t
        lift = 0f
        lines[i].point(t, tip)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = canvas.withSave {
        canvas.clipOutRect(stop)
        paper?.let { sheet ->
            canvas.concat(placement)
            val scale = 1f - 0.04f * (1f - entrance) * (1f - entrance)
            canvas.scale(scale, scale, sheet.centerX(), sheet.centerY())
            drawPaper(canvas, sheet)
            lines[index].paint(canvas, brush, progress)
        }
        if (fade < 1f) {
            val alpha = if (paper == null) 1f else minOf(entrance, 1f - fade)
            val size = 0.79f + 0.14f * lift + 0.12f * fade
            if (alpha < 1f) {
                val pad = 36f * dp
                canvas.saveLayerAlpha(tip[0] - pad, tip[1] - pad, tip[0] + pad, tip[1] + pad, (255 * alpha).roundToInt())
            }
            nib.draw(canvas, tip[0], tip[1] - 5f * dp * fade, size, -5f - 13f * lift)
        }
    }

    // Cache the paper, shadow and dry strokes between pen lifts.
    private fun drawPaper(canvas: Canvas, sheet: RectF) {
        val layer = dryInk
        if (!canvas.isHardwareAccelerated || layer == null) return drawDryInk(canvas, sheet)
        if (recorded != index || !layer.hasDisplayList()) {
            val recording = layer.beginRecording()
            try {
                recording.translate(-layer.left.toFloat(), -layer.top.toFloat())
                drawDryInk(recording, sheet)
            } finally {
                layer.endRecording()
            }
            recorded = index
        }
        canvas.drawRenderNode(layer)
    }

    private fun drawDryInk(canvas: Canvas, sheet: RectF) {
        brush.style = Paint.Style.FILL
        brush.color = 0xFFFFFFFF.toInt()
        brush.shader = backgroundInk
        brush.setShadowLayer(9f * dp, 0f, 4f * dp, 0x3D351625)
        canvas.drawRoundRect(sheet, 22f * dp, 22f * dp, brush)
        brush.clearShadowLayer()
        brush.shader = null
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = dp
        brush.color = 0x24A85B36
        canvas.drawRoundRect(sheet, 22f * dp, 22f * dp, brush)
        for (i in 0 until index) lines[i].paint(canvas, brush, 1f)
    }
}
