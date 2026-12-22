package dev.freedive

import android.animation.ValueAnimator
import android.annotation.SuppressLint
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
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal data class PillColors(
    val background: Int, val stroke: Int, val text: Int, val hint: Int, val accent: Int
)

internal fun LinearLayout.pillSurface(compact: Boolean = false, palette: PillColors? = null) {
    val density = resources.displayMetrics.density
    val side = if (compact) (10 * density).roundToInt() else 0
    val inset = if (compact) (8 * density).roundToInt() else (2 * density).roundToInt()
    val stops = palette?.let { intArrayOf(it.background, it.background) }
        ?: intArrayOf(0xFF302E47.toInt(), context.getColor(R.color.pip_night))
    val glass = GradientDrawable(GradientDrawable.Orientation.TL_BR, stops).apply {
        cornerRadius = 48 * density
        setStroke((0.8f * density).roundToInt().coerceAtLeast(1), palette?.stroke ?: context.getColor(R.color.pip_night_stroke))
    }
    background = InsetDrawable(glass, side, inset, side, inset)
    setPadding(0, 0, 0, 0)
    gravity = Gravity.CENTER_VERTICAL
    elevation = 3 * density
    isBaselineAligned = false
}

internal fun TextView.pillText(palette: PillColors? = null) {
    val density = resources.displayMetrics.density
    isSingleLine = true
    textSize = 14f
    typeface = Typeface.create(resources.getFont(R.font.pip_sans), 570, false)
    setTextColor(palette?.text ?: 0xFFFCFAF7.toInt())
    setHintTextColor(palette?.hint ?: context.getColor(R.color.pip_night_muted))
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    background = null
    minHeight = (48 * density).roundToInt()
    val vertical = (10 * density).roundToInt()
    setPaddingRelative((14 * density).roundToInt(), vertical, 0, vertical)
}

internal fun TextView.traceSpeechFeedback(stage: String) {
    if (!BuildConfig.DEBUG || !isAttachedToWindow || !isHardwareAccelerated) return
    val label = text
    viewTreeObserver.registerFrameCommitCallback {
        if (isShown && text == label) PipTiming.mark(stage)
    }
}

// Show progress without putting a partial transcript in the editor.
internal class VoicePill @JvmOverloads constructor(context: Context, private val palette: PillColors? = null) :
    LinearLayout(context), LocalVoice.Feedback {
    private enum class Stage { STARTING, TALK, LISTENING, FINISHING }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val message = TextView(context).apply {
        id = R.id.pill_message
        pillText(palette)
        isSingleLine = false
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        isSaveEnabled = false
        filterTouchesWhenObscured = true
        setOnClickListener { type() }
    }
    private val prefix = TextView(context).apply {
        pillText(palette)
        visibility = GONE
        setOnClickListener { type() }
    }
    // Keep Stop in one place as the label changes, including at large text sizes.
    private val expandedWidth = run {
        fun labelWidth(id: Int) = message.paint.measureText(context.getString(id)).roundToInt()
        val widest = maxOf(labelWidth(R.string.pill_starting) + dp(20), labelWidth(R.string.pill_finishing),
            labelWidth(R.string.pill_talk) + dp(20))
        maxOf(dp(240), widest + message.paddingStart + dp(52))
    }
    private val meter = VoiceMeter(context, palette?.accent ?: Color.WHITE).apply { id = R.id.pill_meter }
    @SuppressLint("AppCompatCustomView")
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
    private val capsule = LinearLayout(context).apply {
        addView(prefix, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(message, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(meter, dp(20), dp(24))
        addView(stop, dp(48), dp(48))
    }
    private val logo = PipButton(context).apply {
        id = R.id.pill_logo
        mood = PipMood.LISTENING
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
            setColor(palette?.background ?: context.getColor(R.color.pip_night_surface))
            if (palette != null) setStroke(dp(1), palette.stroke)
        }, dp(12))
        if (palette != null) setColorFilter(palette.hint)
        setPadding(0, 0, 0, 0)
        filterTouchesWhenObscured = true
        setOnClickListener { options?.invoke() }
    }
    private val mascot = FrameLayout(context).apply {
        addView(logo, FrameLayout.LayoutParams(dp(70), dp(48), Gravity.CENTER))
        addView(settings, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END))
    }
    private var liveLabel: String? = null
    private var finishingLabel: String? = null
    private var sessionWidth = expandedWidth
    private val fold = Runnable {
        if (!message.isPressed && !stop.isPressed && !message.isAccessibilityFocused) {
            message.text = liveLabel ?: context.getString(R.string.pill_listening)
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

    fun afterStopIsVisible(start: () -> Unit, unavailable: () -> Unit) {
        val observer = viewTreeObserver
        val listener = object : ViewTreeObserver.OnPreDrawListener, OnAttachStateChangeListener {
            private fun remove() {
                (if (observer.isAlive) observer else viewTreeObserver).removeOnPreDrawListener(this)
                removeOnAttachStateChangeListener(this)
            }

            override fun onPreDraw(): Boolean {
                remove()
                post {
                    if (isShown && stop.isShown && stop.width > 0) start() else unavailable()
                }
                return true
            }

            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) = remove()
        }
        addOnAttachStateChangeListener(listener)
        observer.addOnPreDrawListener(listener)
    }

    fun begin(live: String? = null, starting: String? = null, finishing: String? = null) {
        reset()
        liveLabel = live
        finishingLabel = finishing
        visibility = VISIBLE
        message.textSize = 14f
        val label = listOfNotNull(live, starting, finishing).maxOfOrNull { message.paint.measureText(it) } ?: 0f
        sessionWidth = maxOf(expandedWidth, minOf(dp(300), label.roundToInt() + dp(86)))
        message.text = starting ?: context.getString(R.string.pill_starting)
        display(Stage.STARTING)
    }

    override fun ready() {
        message.text = liveLabel ?: context.getString(R.string.pill_talk)
        display(Stage.TALK)
        message.traceSpeechFeedback("listening_commit")
        postDelayed(fold, 1000)
    }

    override fun level(rmsDb: Float) {
        val strength = if (rmsDb.isFinite()) ((rmsDb + 2f) / 12f).coerceIn(0f, 1f) else 0f
        meter.strength = strength
        logo.level = strength
    }

    fun endLive() {
        liveLabel = null
        finishingLabel = null
        if (prefix.visibility == VISIBLE) {
            prefix.visibility = GONE
            message.setPaddingRelative(dp(14), dp(10), 0, dp(10))
        }
    }

    fun partial(text: String, mode: String? = null) {
        removeCallbacks(fold)
        if (meter.visibility == GONE) display(Stage.TALK)
        if (message.ellipsize == TextUtils.TruncateAt.END) {
            if (resources.configuration.fontScale > 1.2f) {
                // Keep the newest words in view, including corrections.
                message.ellipsize = null
                message.gravity = Gravity.BOTTOM or Gravity.START
            } else {
                message.isSingleLine = true
                message.ellipsize = TextUtils.TruncateAt.START
            }
        }
        if (mode != null && prefix.visibility != VISIBLE) {
            prefix.text = mode
            prefix.visibility = VISIBLE
            message.setPaddingRelative(dp(4), dp(10), 0, dp(10))
        }
        message.text = text
    }

    override fun processing() {
        removeCallbacks(fold)
        message.text = finishingLabel ?: context.getString(R.string.pill_finishing)
        display(Stage.FINISHING)
        message.traceSpeechFeedback("finishing_commit")
    }

    private fun display(stage: Stage) {
        if (message.ellipsize != TextUtils.TruncateAt.END) {
            prefix.visibility = GONE
            message.isSingleLine = false
            message.maxLines = 2
            message.ellipsize = TextUtils.TruncateAt.END
            message.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            message.scrollTo(0, 0)
        }
        val starting = stage == Stage.STARTING
        val compact = stage == Stage.LISTENING
        val showLogo = stage == Stage.TALK || compact
        val entering = showLogo && mascot.visibility != VISIBLE
        mascot.visibility = if (showLogo) VISIBLE else GONE
        settings.visibility = if (options != null) VISIBLE else GONE
        meter.spinner = starting
        meter.visibility = if (starting || stage == Stage.TALK) VISIBLE else GONE
        if (starting || stage == Stage.TALK) meter.invalidate()
        stop.setImageResource(R.drawable.pill_stop)
        stop.scaleType = ImageView.ScaleType.FIT_CENTER
        // Keep 48 dp touch targets around the smaller visible listening control.
        capsule.pillSurface(compact, palette)
        message.textSize = if (compact) 12f else 14f
        message.setPaddingRelative(dp(if (compact) 21 else 14), dp(10), 0, dp(10))
        if (compact) {
            stop.setPadding(dp(16), dp(16), dp(16), dp(16))
        } else {
            stop.setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        preferredWidth = if (compact) {
            maxOf(message.paint.measureText(message.text.toString()).roundToInt() + dp(71), dp(144))
        } else sessionWidth
        if (entering && ValueAnimator.areAnimatorsEnabled()) {
            mascot.alpha = 0f
            mascot.animate().alpha(1f).setDuration(145).start()
        }
        resized()
    }

    fun reset() {
        endLive()
        removeCallbacks(fold)
        mascot.animate().cancel()
        mascot.alpha = 1f
        logo.level = 0f
        meter.strength = 0f
        message.text = ""
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}

private class VoiceMeter @JvmOverloads constructor(context: Context, tint: Int = Color.WHITE) : View(context) {
    var spinner = false
    private val unit = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2 * unit
        color = tint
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
            paint.alpha = 255
            heights.forEachIndexed { index, height ->
                val x = (index - 1.5f) * 4.3f * unit
                val h = (0.45f + height * strength / 2f) * unit
                canvas.drawLine(x, -h, x, h, paint)
            }
        }
    }
}
