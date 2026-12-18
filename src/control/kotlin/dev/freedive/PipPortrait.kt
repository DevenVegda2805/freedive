package dev.freedive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.AnimationDrawable
import android.view.Gravity
import android.view.animation.Animation
import android.view.animation.TranslateAnimation
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt

internal class PipPortrait(context: Context) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val hills = requireNotNull(ContextCompat.getDrawable(context, R.drawable.pip_hills))
    private val edges = Paint()
    private val sky = context.getColor(R.color.pip_blue)
    private val paper = context.getColor(R.color.pip_paper)
    private val idle = ContextCompat.getDrawable(context, R.drawable.pip_portrait_idle) as AnimationDrawable
    private val pip = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageDrawable(idle)
        contentDescription = context.getString(R.string.pip_wave)
    }
    private val shadow = Paint().apply {
        shader = RadialGradient(0f, 0f, 1f, 0x38633E5D, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }
    // Keep the touch target and accessibility bounds still while Pip moves.
    private val breath = TranslateAnimation(0f, 0f, 0f, -3f * density).apply {
        duration = 1050
        repeatMode = Animation.REVERSE
        repeatCount = 1
    }
    private val breathe = object : Runnable {
        override fun run() {
            if (!isShown || !ValueAnimator.areAnimatorsEnabled()) return
            pip.startAnimation(breath)
            pip.postDelayed(this, 6600)
        }
    }
    private val settle = Runnable {
        pip.setImageDrawable(idle)
        if (isShown && ValueAnimator.areAnimatorsEnabled()) idle.start()
    }
    private val maxSize = (300 * density).roundToInt()

    init {
        setWillNotDraw(false)
        addView(pip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        pip.setOnClickListener {
            pip.removeCallbacks(settle)
            idle.stop()
            pip.setImageResource(R.drawable.pip_done)
            pip.postDelayed(settle, 1300)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val size = minOf(maxSize, measuredWidth, (measuredHeight * 0.66f).toInt())
        val exact = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        pip.measure(exact, exact)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val size = pip.measuredWidth
        val x = (width - size) / 2
        val y = (height * HILL_TOP - size * 0.87f).toInt()
        pip.layout(x, y, x + size, y + size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h == 0) return
        val scale = maxOf(w.toFloat() / hills.intrinsicWidth, h.toFloat() / hills.intrinsicHeight)
        val imageWidth = (hills.intrinsicWidth * scale).toInt()
        val imageHeight = (hills.intrinsicHeight * scale).toInt()
        val x = (w - imageWidth) / 2
        val y = ((h - imageHeight) * HILL_TOP).toInt()
        hills.setBounds(x, y, x + imageWidth, y + imageHeight)
        edges.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(sky, sky and 0xFFFFFF, paper and 0xFFFFFF, paper),
            floatArrayOf(0f, 0.19f, 0.74f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        pip.removeCallbacks(breathe)
        if (isVisible && ValueAnimator.areAnimatorsEnabled()) {
            pip.postDelayed(breathe, 1200)
            settle.run()
        } else {
            pip.clearAnimation()
            idle.stop()
            pip.removeCallbacks(settle)
            pip.setImageResource(R.drawable.pip_idle)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hills.draw(canvas)
        canvas.drawPaint(edges)
        canvas.withTranslation(width / 2f, pip.bottom - pip.height * 0.085f) {
            scale(pip.width * 0.44f, pip.height * 0.065f)
            drawCircle(0f, 0f, 1f, shadow)
        }
    }

    private companion object {
        // Align the paws with the top of the foreground hill at any crop.
        const val HILL_TOP = 0.746f
    }
}
