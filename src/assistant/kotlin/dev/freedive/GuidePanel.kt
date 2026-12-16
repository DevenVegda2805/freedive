package dev.freedive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal class GuidePanel(private val context: Context) {
    enum class Mode { ASK, ANSWER, MARK, SHORTCUT, LABELS, HINT, CHECKING, PREVIEW, DONE }

    private val mint = Color.rgb(119, 235, 208)
    private val ink = Color.rgb(6, 22, 32)
    private val slate = Color.rgb(20, 47, 60)
    val compact = context.resources.configuration.run { screenWidthDp < 300 * fontScale }
    private var placement = Gravity.BOTTOM
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private fun tile(tint: Int, radius: Int = 14) = GradientDrawable().apply {
        setColor(tint)
        cornerRadius = dp(radius).toFloat()
    }

    private fun button(textId: Int, color: Int = slate, textColor: Int = Color.WHITE) =
        Button(context).apply {
            setText(textId)
            textSize = 15f
            isAllCaps = false
            minHeight = dp(48)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), tile(color), null)
            setTextColor(textColor)
        }

    val layer = FrameLayout(context).apply {
        isSaveFromParentEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    private val annotation = GuideInk(context).apply {
        contentDescription = context.getString(R.string.guide_annotation)
    }
    private var pendingInk: (() -> Unit)? = null
    private val box = View(context).apply {
        val border = tile(Color.TRANSPARENT, 10).apply { setStroke(dp(5), ink) }
        val ring = tile(Color.TRANSPARENT, 8).apply { setStroke(dp(2), mint) }
        background = LayerDrawable(arrayOf(border, ring)).apply {
            setLayerInset(1, dp(1), dp(1), dp(1), dp(1))
        }
        contentDescription = context.getString(R.string.guide_highlight)
        visibility = View.GONE
    }
    private val bar = LinearLayout(context).apply {
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = tile(ink, 20).apply { setStroke(dp(1), Color.rgb(50, 81, 96)) }
        elevation = dp(8).toFloat()
        orientation = LinearLayout.VERTICAL
        isClickable = true
    }
    val status = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        setPadding(dp(4), 0, dp(4), dp(8))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val input = EditText(context).apply {
        setSingleLine()
        textSize = 16f
        minHeight = dp(48)
        setTextColor(Color.WHITE)
        setHintTextColor(Color.rgb(171, 197, 209))
        background = tile(ink).apply { setStroke(dp(1), Color.rgb(68, 108, 120)) }
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isSaveEnabled = false
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
    }
    val labels = button(R.string.guide_labels, slate, mint)
    val speak = button(R.string.speak)
    val approve = button(R.string.confirm, mint, ink)
    val primary = button(R.string.find, mint, ink)
    val edit = button(R.string.edit)
    val stop = button(R.string.stop, Color.rgb(66, 38, 48), Color.rgb(255, 178, 179))
    val done = button(R.string.done, mint, ink)
    private val caption = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 16f
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(6), 0, dp(4), 0)
        isSaveEnabled = false
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val chips = LinearLayout(context)
    private val strip = HorizontalScrollView(context).apply { addView(chips) }
    private val query = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(labels, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginStart = dp(6)
        })
    }

    var mode = Mode.ASK
        private set

    init {
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(status)
            addView(query)
            addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        }
        // Keep the exit row pinned above the keyboard on short screens.
        bar.addView(ScrollView(context).apply { addView(body) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        val controls = LinearLayout(context).apply {
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54)
            addView(caption, LinearLayout.LayoutParams(0, WRAP_CONTENT, if (compact) 1.6f else 2.5f))
        }
        // Open it and Confirm occupy different positions, even during a rapid double tap.
        for (control in listOf(speak, approve, primary, edit, stop, done)) {
            val weight = when (control) {
                primary -> 1.3f
                speak -> 1.15f
                else -> 1f
            }
            if (compact) control.setPadding(dp(3), dp(6), dp(3), dp(6))
            control.maxLines = 1
            if (control.textSize.roundToInt() > dp(14)) {
                control.setAutoSizeTextTypeUniformWithConfiguration(
                    dp(14), control.textSize.roundToInt(), dp(1), TypedValue.COMPLEX_UNIT_PX)
            }
            controls.addView(control, LinearLayout.LayoutParams(0, MATCH_PARENT, weight).apply {
                setMargins(dp(2), dp(6), dp(2), 0)
            })
        }
        bar.addView(controls)
        layer.addView(annotation, MATCH_PARENT, MATCH_PARENT)
        layer.addView(box)
        layer.addView(bar)
        layer.setOnApplyWindowInsetsListener { _, insets ->
            position(placement, insets)
            insets
        }
        // Wait for the keyboard to close and the bar to take its final position.
        layer.viewTreeObserver.addOnPreDrawListener {
            val draw = pendingInk
            if (draw != null && layer.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) != true) {
                pendingInk = null
                draw()
            }
            true
        }
        show(Mode.ASK, false)
        position(Gravity.BOTTOM)
    }

    fun show(next: Mode, hasLabels: Boolean) {
        mode = next
        val marked = next == Mode.MARK
        val browsing = next == Mode.LABELS
        val preview = next == Mode.PREVIEW
        val finished = next == Mode.DONE
        val working = next == Mode.CHECKING
        if (next == Mode.ASK || next == Mode.SHORTCUT || browsing || finished) clearHighlight()
        if (finished || !hasLabels) position(Gravity.BOTTOM)
        status.visible(!marked)
        caption.visible(marked)
        caption.text = if (marked) input.text.toString() else ""
        if (!browsing) chips.removeAllViews()
        strip.visible(browsing)
        labels.visible(hasLabels && !working && !preview && !finished && !marked)
        labels.setText(if (browsing) R.string.guide_back else R.string.guide_labels)
        query.visible(!finished && !marked)
        speak.visible(!preview && !finished && !browsing && !marked)
        speak.isEnabled = !working
        approve.visible(preview)
        edit.visible(preview || marked)
        primary.visible(!preview && !finished && !marked)
        primary.isEnabled = !working
        primary.maxLines = if (next == Mode.SHORTCUT) 2 else 1
        primary.setText(when (next) {
            Mode.SHORTCUT -> R.string.find_weekend
            Mode.HINT -> R.string.open_it
            Mode.CHECKING -> R.string.checking
            else -> R.string.find
        })
        stop.visible(!finished)
        done.visible(finished)
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    fun displayChoices(choices: List<GuideChoice>, select: (String) -> Unit) {
        chips.removeAllViews()
        strip.scrollTo(0, 0)
        strip.visible(choices.isNotEmpty())
        for (choice in choices) {
            val chip = button(R.string.find, slate, mint).apply {
                maxWidth = dp(220)
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
                isEnabled = choice.count == 1
                text = if (isEnabled) choice.label else context.getString(R.string.guide_count, choice.label, choice.count)
                if (!isEnabled) setTextColor(Color.LTGRAY)
                setOnClickListener { if (isAttachedToWindow && isEnabled) select(choice.label) }
            }
            chips.addView(chip, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = dp(6)
            })
        }
    }

    private fun position(gravity: Int, insets: WindowInsets? = layer.rootWindowInsets) {
        placement = gravity
        val edges = insets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val keyboard = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        val gutter = maxOf(dp(10), (layer.width - dp(540)) / 2)
        bar.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, gravity).apply {
            setMargins(gutter + (edges?.left ?: 0), dp(6) + (edges?.top ?: 0),
                gutter + (edges?.right ?: 0), dp(6) + maxOf(edges?.bottom ?: 0, keyboard))
        }
    }

    fun showAnswer(answer: String) {
        position(Gravity.BOTTOM)
        status.text = answerText(answer, mint)
    }

    fun clearHighlight() {
        pendingInk = null
        annotation.clear()
        box.visibility = View.GONE
    }

    private fun localBounds(screenBounds: Rect): Rect {
        val origin = IntArray(2)
        layer.getLocationOnScreen(origin)
        return Rect(screenBounds).apply { offset(-origin[0], -origin[1]) }
    }

    fun annotate(shape: InkShape, screenBounds: Rect?) {
        val target = screenBounds?.let(::localBounds)
        show(Mode.MARK, true)
        position(if (target != null && target.bottom > layer.height - dp(138)) Gravity.TOP else Gravity.BOTTOM)
        pendingInk = {
            val edges = layer.rootWindowInsets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val safe = Rect(edges?.left ?: 0, edges?.top ?: 0, layer.width - (edges?.right ?: 0),
                layer.height - (edges?.bottom ?: 0))
            if (placement == Gravity.TOP) safe.top = bar.bottom else safe.bottom = bar.top
            safe.inset(dp(5), dp(5))
            if (safe.isEmpty || (target != null && !safe.contains(target)) ||
                !annotation.drawMark(shape, target, safe)) {
                show(Mode.ASK, true)
                status.setText(R.string.guide_clipped)
            }
        }
    }

    fun highlight(screenBounds: Rect, draft: Boolean = false): Boolean {
        val bounds = localBounds(screenBounds)
        if (!bounds.intersect(0, 0, layer.width, layer.height)) return false
        // A draft must leave the keyboard and Stop button in place.
        if (!draft) position(if (bounds.centerY() > layer.height / 2) Gravity.TOP else Gravity.BOTTOM)
        bounds.inset(-dp(6), -dp(6))
        if (!bounds.intersect(0, 0, layer.width, layer.height)) return false
        box.layoutParams = FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }
        box.alpha = if (draft) 0.8f else 1f
        box.visibility = View.VISIBLE
        return true
    }
}
