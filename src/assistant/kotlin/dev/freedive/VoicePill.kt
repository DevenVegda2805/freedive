package dev.freedive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal fun LinearLayout.pillSurface(compact: Boolean = false) {
    val density = resources.displayMetrics.density
    val side = if (compact) (10 * density).roundToInt() else 0
    val inset = if (compact) side else (6 * density).roundToInt()
    val glass = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(0xFB2D2D2F.toInt(), 0xF9232325.toInt(), 0xFC2C2C2E.toInt())).apply {
        cornerRadius = 48 * density
        setStroke((0.6f * density).roundToInt().coerceAtLeast(1), 0x38FFFFFF)
    }
    background = InsetDrawable(glass, side, inset, side, inset)
    setPadding(0, 0, 0, 0)
    gravity = Gravity.CENTER_VERTICAL
    elevation = 3 * density
    isBaselineAligned = false
}

internal fun TextView.pillText() {
    val density = resources.displayMetrics.density
    isSingleLine = true
    textSize = 14f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(0xFFF3F3F4.toInt())
    setHintTextColor(0xFFC1C1C4.toInt())
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    background = null
    minHeight = (48 * density).roundToInt()
    val vertical = (10 * density).roundToInt()
    setPaddingRelative((14 * density).roundToInt(), vertical, 0, vertical)
}

// Show progress without putting a partial transcript in the editor.
internal class VoicePill(context: Context) : LinearLayout(context), LocalVoice.Feedback {
    private enum class Stage { STARTING, TALK, LISTENING, FINISHING }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val message = TextView(context).apply {
        id = R.id.pill_message
        pillText()
        ellipsize = TextUtils.TruncateAt.END
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        isSaveEnabled = false
        filterTouchesWhenObscured = true
        setOnClickListener { type() }
    }
    // Keep Stop in one place as the label changes, including at large text sizes.
    private val expandedWidth = run {
        fun labelWidth(id: Int) = message.paint.measureText(context.getString(id)).roundToInt()
        val widest = maxOf(labelWidth(R.string.pill_starting), labelWidth(R.string.pill_finishing),
            labelWidth(R.string.pill_talk) + dp(20))
        maxOf(dp(240), widest + message.paddingStart + dp(52))
    }
    private val meter = VoiceMeter(context).apply { id = R.id.pill_meter }
    private val stop = object : ImageButton(context) {
        override fun performClick() = super.performClick()

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) performClick()
            return true
        }
    }.apply {
        id = R.id.pill_stop
        background = null
        contentDescription = context.getString(R.string.pill_stop)
        filterTouchesWhenObscured = true
        setOnClickListener { cancel() }
    }
    private val startup = VoiceMeter(context).apply { spinner = true }
    private val capsule = LinearLayout(context).apply {
        addView(message, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(meter, dp(20), dp(24))
        addView(FrameLayout(context).apply {
            addView(stop, dp(48), dp(48))
            addView(startup, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.END or Gravity.CENTER_VERTICAL)
                .apply { marginEnd = dp(6) })
        }, dp(48), dp(48))
    }
    private val logo = ImageButton(context).apply {
        id = R.id.pill_logo
        background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(23).toFloat()
            colors = intArrayOf(0x7539C9FF, Color.TRANSPARENT)
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(0, dp(2), 0, 0)
        setImageResource(R.drawable.manta)
        contentDescription = context.getString(R.string.pill_type)
        filterTouchesWhenObscured = true
        setOnClickListener { type() }
    }
    private val settings = ImageButton(context).apply {
        id = R.id.pill_options
        contentDescription = context.getString(R.string.pill_options)
        setImageResource(R.drawable.pill_options)
        background = InsetDrawable(GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xD528282A.toInt())
        }, dp(12))
        setPadding(0, 0, 0, 0)
        filterTouchesWhenObscured = true
        setOnClickListener { options?.invoke() }
    }
    private val mascot = FrameLayout(context).apply {
        addView(logo, FrameLayout.LayoutParams(dp(70), dp(48), Gravity.CENTER))
        addView(settings, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END))
    }
    private val fold = Runnable {
        if (!message.isPressed && !stop.isPressed && !message.isAccessibilityFocused) {
            message.setText(R.string.pill_listening)
            display(Stage.LISTENING)
        }
    }
    var type: () -> Unit = {}
    var cancel: () -> Unit = {}
    var options: (() -> Unit)? = null
    var resized: () -> Unit = {}
    var preferredWidth = expandedWidth
        private set

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        visibility = GONE
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        addView(mascot, dp(144), dp(48))
        addView(capsule, MATCH_PARENT, WRAP_CONTENT)
    }

    fun begin() {
        reset()
        visibility = VISIBLE
        message.setText(R.string.pill_starting)
        display(Stage.STARTING)
    }

    override fun ready() {
        message.setText(R.string.pill_talk)
        display(Stage.TALK)
        postDelayed(fold, 1000)
    }

    override fun level(rmsDb: Float) {
        val strength = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
        meter.strength = strength
        if (ValueAnimator.areAnimatorsEnabled()) {
            logo.scaleX = 1f + 0.045f * strength
            logo.scaleY = logo.scaleX
        }
    }

    fun partial(text: String) {
        removeCallbacks(fold)
        message.text = text
        if (meter.visibility == GONE) display(Stage.TALK)
    }

    override fun processing() {
        removeCallbacks(fold)
        message.setText(R.string.pill_finishing)
        display(Stage.FINISHING)
    }

    private fun display(stage: Stage) {
        val starting = stage == Stage.STARTING
        val compact = stage == Stage.LISTENING
        val showLogo = stage == Stage.TALK || compact
        val entering = showLogo && mascot.visibility != VISIBLE
        mascot.visibility = if (showLogo) VISIBLE else GONE
        settings.visibility = if (options != null) VISIBLE else GONE
        startup.visibility = if (starting) VISIBLE else GONE
        meter.visibility = if (stage == Stage.TALK) VISIBLE else GONE
        stop.setImageResource(if (starting) 0 else R.drawable.pill_stop)
        stop.scaleType = ImageView.ScaleType.FIT_CENTER
        // Keep 48 dp touch targets around the smaller visible listening control.
        capsule.pillSurface(compact)
        message.textSize = if (compact) 12f else 14f
        message.setPaddingRelative(dp(if (compact) 21 else 14), dp(10), 0, dp(10))
        if (compact) {
            stop.setPadding(dp(16), dp(16), dp(16), dp(16))
        } else {
            stop.setPaddingRelative(dp(18), dp(12), dp(6), dp(12))
        }
        val width = if (compact) message.paint.measureText(message.text.toString()).roundToInt() + dp(71)
            else MATCH_PARENT
        preferredWidth = if (compact) maxOf(width, dp(144)) else expandedWidth
        capsule.layoutParams = LayoutParams(width, WRAP_CONTENT)
        if (entering && ValueAnimator.areAnimatorsEnabled()) {
            mascot.alpha = 0f
            mascot.animate().alpha(1f).setDuration(145).start()
        }
        resized()
    }

    fun reset() {
        removeCallbacks(fold)
        mascot.animate().cancel()
        mascot.alpha = 1f
        logo.scaleX = 1f
        logo.scaleY = 1f
        meter.strength = 0f
        message.text = ""
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}

private class VoiceMeter(context: Context) : View(context) {
    var spinner = false
    private val unit = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2 * unit
        color = Color.WHITE
    }
    private val heights = floatArrayOf(5f, 12f, 9f, 4f)
    var strength = 0f
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        canvas.translate(width / 2f, height / 2f)
        if (spinner) {
            val animate = ValueAnimator.areAnimatorsEnabled()
            val step = if (animate) (SystemClock.uptimeMillis() / 75L % 12).toInt() else 0
            canvas.rotate(step * 30f)
            repeat(12) {
                paint.alpha = 40 + it * 15
                canvas.drawLine(0f, 4 * unit, 0f, 6.5f * unit, paint)
                canvas.rotate(30f)
            }
            if (animate) postInvalidateDelayed(75)
        } else {
            heights.forEachIndexed { index, height ->
                val x = (index - 1.5f) * 4.3f * unit
                val h = (0.45f + height * strength / 2f) * unit
                canvas.drawLine(x, -h, x, h, paint)
            }
        }
    }
}
