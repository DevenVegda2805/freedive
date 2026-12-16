package dev.freedive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal class ControlViews(val context: Context) {
    val ink = context.getColor(R.color.ocean)
    val mint = Color.rgb(119, 235, 208)
    val muted = Color.rgb(183, 205, 215)
    val surface = Color.rgb(20, 47, 60)
    val rose = Color.rgb(255, 184, 181)
    val config = context.resources.configuration
    val compact = config.screenWidthDp < 350 || config.fontScale > 1.25f

    fun dp(size: Int) = (size * context.resources.displayMetrics.density).roundToInt()
    fun shape(color: Int, radius: Int = 15) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun LinearLayout.line(view: View, gap: Int = 8) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) })
    }

    fun LinearLayout.row(vararg cells: View, gap: Int = 8, stack: Boolean = false) {
        val row = LinearLayout(context).apply {
            orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }
        cells.forEachIndexed { i, cell ->
            val params = if (stack) LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (i > 0) topMargin = dp(7)
            } else LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                if (i > 0) marginStart = dp(7)
            }
            row.addView(cell, params)
        }
        line(row, gap)
    }

    fun label(id: Int = 0, size: Int = 16, color: Int = muted) = TextView(context).apply {
        if (id != 0) setText(id)
        textSize = size.toFloat()
        setTextColor(color)
        setLineSpacing(dp(2).toFloat(), 1f)
        isSaveEnabled = false
    }

    fun title(id: Int, size: Int = 22) = label(id, size, Color.WHITE).apply {
        setTypeface(null, Typeface.BOLD)
        isAccessibilityHeading = true
    }

    fun button(title: Int, id: Int = View.NO_ID, color: Int = surface) = Button(context).apply {
        this.id = id
        setText(title)
        isAllCaps = false
        textSize = 15f
        minWidth = dp(48)
        minHeight = dp(48)
        setPadding(dp(8), dp(9), dp(8), dp(9))
        stateListAnimator = null
        elevation = 0f
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(color), null)
        setTextColor(if (color == surface) mint else ink)
        filterTouchesWhenObscured = true
        isSaveEnabled = false
    }

    fun field(hint: Int, id: Int) = EditText(context).apply {
        this.id = id
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_ACTION_DONE
        setHint(hint)
        textSize = 16f
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        minHeight = dp(52)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = shape(surface).apply { setStroke(dp(1), Color.rgb(54, 94, 104)) }
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        isSaveEnabled = false
        filterTouchesWhenObscured = true
    }

    fun check(title: Int, id: Int) = CheckBox(context).apply {
        this.id = id
        setText(title)
        setTextColor(muted)
        textSize = 15f
        minHeight = dp(48)
        isSaveEnabled = false
        filterTouchesWhenObscured = true
    }

    fun page(body: LinearLayout.() -> Unit) = ScrollView(context).apply {
        setBackgroundColor(ink)
        isFillViewport = true
        isFocusableInTouchMode = true
        setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val margin = maxOf(dp(20), dp((config.screenWidthDp - 560) / 2))
        addView(column().apply {
            setPadding(margin, dp(24), margin, dp(28))
            body()
        }, MATCH_PARENT, WRAP_CONTENT)
    }
}
