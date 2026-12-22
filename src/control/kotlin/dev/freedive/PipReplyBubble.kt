package dev.freedive

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import kotlin.math.roundToInt

// Lay the text out once. Only the mask and leading dot move during the reveal.
@SuppressLint("ViewConstructor")
internal class PipReplyBubble(
    ui: ControlViews,
    private val area: ScrollView,
    body: TextView,
    voice: Boolean,
    dismiss: Runnable
) : LinearLayout(ui.context) {
    private val density = resources.displayMetrics.density
    private val paper = if (voice) Color.WHITE else 0xff09090b.toInt()
    private val border = if (voice) 0x18000000 else 0x40ffffff
    private val ink = if (voice) 0xff161619.toInt() else Color.WHITE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val mask = Path()
    private val bubble = RectF()
    private var radius = 0f
    private var progress = 1f
    private var animation: ValueAnimator? = null
    private val close = View(context).apply {
        id = R.id.pip_answer_close
        contentDescription = context.getString(R.string.pip_answer_close)
        filterTouchesWhenObscured = true
        setOnClickListener { dismiss.run() }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        body.setTextColor(ink)
        body.setPadding(ui.dp(16), ui.dp(11), ui.dp(16), ui.dp(11))
        area.isVerticalScrollBarEnabled = true
        area.addView(body, LayoutParams.MATCH_PARENT, WRAP_CONTENT)
        addView(area, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1f))
        addView(close, ui.dp(48), ui.dp(48))
        elevation = ui.dp(5).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(bubble.left.toInt(), bubble.top.toInt(),
                    bubble.right.toInt(), bubble.bottom.toInt(), radius)
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ValueAnimator.areAnimatorsEnabled() ||
            context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) return
        progress = 0f
        animation = ValueAnimator.ofFloat(0f, 1f).apply {
            interpolator = LinearInterpolator()
            duration = (490 + measuredWidth / density * 0.8f).roundToInt().toLong()
            addUpdateListener {
                progress = it.animatedFraction
                invalidateOutline()
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animation?.cancel()
        animation = null
        progress = 1f
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val direction = if (rtl) -1 else 1
        val start = if (rtl) area.right.toFloat() else area.left.toFloat()
        val cy = area.top + area.height * .5f
        val grow = (progress / .76f).coerceAtMost(1f)
        val pop = ((progress - .76f) / .24f).coerceIn(0f, 1f)
        val ease = pop * (2f - pop)
        val seed = minOf(30f * density, area.width.toFloat(), area.height.toFloat())
        val w = seed + (area.width - seed) * grow
        val h = seed + (area.height - seed) * grow
        val edge = start + direction * w
        radius = minOf(24f * density, h / 2, w / 2)
        bubble.set(minOf(start, edge), cy - h / 2, maxOf(start, edge), cy + h / 2)
        paint.color = border
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1.6f
        canvas.drawRoundRect(bubble, radius, radius, paint)
        paint.style = Paint.Style.FILL
        paint.color = paper
        canvas.drawRoundRect(bubble, radius, radius, paint)
        val dot = edge + direction * (-seed / 2 + (seed + close.width) / 2 * ease)
        val size = (6f + 4f * ease) * density
        canvas.withSave {
            if (progress < 1f) {
                mask.rewind()
                mask.addRoundRect(bubble, radius, radius, Path.Direction.CW)
                clipPath(mask)
                val cutoff = dot - direction * (size + 4f * density)
                if (rtl) clipRect(cutoff, 0f, width.toFloat(), height.toFloat())
                else clipRect(0f, 0f, cutoff, height.toFloat())
            }
            super.dispatchDraw(canvas)
        }

        // The trailing dot separates into the dismiss button.
        paint.color = border
        canvas.drawCircle(dot, cy, size + density, paint)
        paint.color = paper
        canvas.drawCircle(dot, cy, size, paint)
        if (pop < 1f) {
            canvas.withClip(mask) {
                paint.color = ink
                drawCircle(dot, cy, size, paint)
            }
        }
        if (pop > .5f) {
            paint.color = ink
            paint.alpha = ((pop * 2 - 1) * 220).roundToInt()
            paint.strokeWidth = 1.5f * density
            val arm = 3f * density
            canvas.drawLine(dot - arm, cy - arm, dot + arm, cy + arm, paint)
            canvas.drawLine(dot - arm, cy + arm, dot + arm, cy - arm, paint)
        }
    }
}
