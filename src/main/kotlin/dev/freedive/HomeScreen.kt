package dev.freedive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal class HomeScreen(
    private val context: Context,
    items: List<Item>,
    assistant: Boolean,
    submit: (String) -> Unit
) {
    private val config = context.resources.configuration
    private val wide = config.screenWidthDp >= 720
    private val compact = wide || config.screenHeightDp < 870
    private val columnWidth = if (wide) (config.screenWidthDp - 68) / 2 else config.screenWidthDp - 40
    private val stackControls = minOf(500, columnWidth) < 220 * config.fontScale
    private val ink = context.getColor(R.color.ocean)
    private val panel = Color.rgb(20, 47, 60)
    private val mint = Color.rgb(119, 235, 208)
    private val muted = Color.rgb(171, 197, 209)
    private val selected = intArrayOf(android.R.attr.state_selected)
    private val normal = intArrayOf()
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()

    private fun tile(tint: Int) = GradientDrawable().apply {
        setColor(tint)
        cornerRadius = dp(15).toFloat()
    }

    private fun label(id: Int, size: Int, tint: Int = Color.WHITE) = TextView(context).apply {
        setText(id)
        textSize = size.toFloat()
        setTextColor(tint)
    }

    private fun heading(id: Int, size: Int = 21) = label(id, size).apply {
        setTypeface(null, Typeface.BOLD)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun button(id: Int, color: Int = panel, textColor: Int = Color.WHITE) = Button(context).apply {
        setText(id)
        textSize = 15f
        isAllCaps = false
        minHeight = dp(50)
        stateListAnimator = null
        elevation = 0f
        setPadding(dp(6), dp(10), dp(6), dp(10))
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_activated), normal)
        background = tile(color).apply {
            setColor(ColorStateList(states, intArrayOf(Color.rgb(23, 46, 56), mint, color)))
        }
        setTextColor(ColorStateList(states, intArrayOf(Color.rgb(132, 159, 171), ink, textColor)))
        foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), tile(0x33FFFFFF))
            addState(intArrayOf(android.R.attr.state_focused), tile(Color.TRANSPARENT).apply {
                setStroke(dp(2), Color.WHITE)
            })
        }
    }

    private fun LinearLayout.line(view: View, gap: Int = 0) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) })
    }

    private fun tool(title: Int, icon: Int, viewId: Int) = button(title).apply {
        id = viewId
        if (config.screenHeightDp >= 640 && config.fontScale <= 1.2f) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0)
            compoundDrawablePadding = dp(5)
        }
    }

    private fun LinearLayout.row(gap: Int, stacked: Boolean = stackControls) = LinearLayout(context).also {
        if (stacked) it.orientation = LinearLayout.VERTICAL
        it.isBaselineAligned = false
        it.gravity = Gravity.CENTER_VERTICAL
        line(it, gap)
    }

    private fun LinearLayout.cell(view: View, weight: Float = 1f) {
        if (orientation == LinearLayout.VERTICAL) {
            line(view, if (childCount > 0) 8 else 0)
            return
        }
        val height = if (view is Button && weight > 0f) MATCH_PARENT else WRAP_CONTENT
        addView(view, LinearLayout.LayoutParams(if (weight == 0f) WRAP_CONTENT else 0, height, weight).apply {
            if (childCount > 0) marginStart = dp(8)
        })
    }

    private fun card(item: Item) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = StateListDrawable().apply {
            addState(selected, tile(mint))
            addState(normal, tile(panel))
        }
        clipToOutline = true
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(if (item.label == "Tide") R.drawable.tide else R.drawable.reef)
        }, MATCH_PARENT, dp(if (compact && !wide) 68 else 82))
        line(TextView(context).apply {
            text = item.label
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(ColorStateList(arrayOf(selected, normal), intArrayOf(ink, Color.WHITE)))
        })
    }

    val surface = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(12, 38, 59), ink, ink))
    }
    val root = ScrollView(context)
    val input = EditText(context).apply {
        id = R.id.command
        setHint(R.string.input_hint)
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        textSize = 18f
        background = tile(panel).apply { setStroke(dp(1), Color.rgb(55, 92, 106)) }
        setPadding(dp(16), dp(17), dp(16), dp(17))
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    val status = label(R.string.initial_hint, 16).apply {
        id = R.id.status
        minHeight = dp(if (compact) 50 else 58)
        setPadding(0, dp(9), 0, dp(9))
        gravity = Gravity.CENTER_VERTICAL
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val detail = label(R.string.checking_detail, 17, mint).apply {
        id = R.id.detail
        setPadding(0, dp(12), 0, dp(4))
        visibility = View.GONE
    }
    val preview = button(R.string.preview)
        .apply { id = R.id.preview }
    val confirm = button(R.string.confirm)
        .apply { id = R.id.confirm }
    private fun stopButton() = button(R.string.stop, Color.rgb(66, 38, 48), Color.rgb(255, 178, 179))
    val stop = stopButton().apply { id = R.id.stop }
    private val pinnedStop = stopButton().apply {
        id = R.id.pinned_stop
        visibility = View.GONE
        setOnClickListener { stop.performClick() }
    }
    val change = button(R.string.change_list, ink, mint)
    val speak = if (assistant) button(R.string.speak, panel, mint).apply {
        id = R.id.speak
        if (config.screenWidthDp >= 360 && config.fontScale <= 1.2f) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.tool_mic, 0, 0, 0)
            compoundDrawablePadding = dp(5)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
    } else null
    val language = if (assistant) button(R.string.voice_language, panel, mint).apply { id = R.id.language } else null
    val choose = if (assistant) button(R.string.choose_assistant, panel, mint) else null
    val catalog = button(R.string.catalog, panel, mint).apply { id = R.id.catalog }
    val apps = button(R.string.apps, panel, mint).apply { id = R.id.apps }
    val timer = tool(R.string.timer, R.drawable.tool_countdown, R.id.timer)
    val map = tool(R.string.map, R.drawable.tool_location, R.id.map)
    val day = tool(R.string.day, R.drawable.tool_calendar, R.id.day)
    val suggestion = button(R.string.suggestion_help, panel, mint).apply {
        id = R.id.suggestion
        visibility = View.GONE
    }
    val timerStatus = label(R.string.timer, 20, mint).apply {
        id = R.id.timer_status
        setTypeface(null, Typeface.BOLD)
    }
    val timerControl = button(R.string.pause).apply { id = R.id.timer_control }
    val timerRow = LinearLayout(context).apply {
        if (stackControls) orientation = LinearLayout.VERTICAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
        cell(timerStatus)
        cell(timerControl, 0f)
        visibility = View.GONE
    }
    private val cards = items.associateWith(::card)

    init {
        surface.addView(root, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        surface.addView(pinnedStop, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            val margin = dp(maxOf(20, (config.screenWidthDp - 500) / 2))
            setMargins(margin, dp(5), margin, dp(9))
        })
        if (Build.VERSION.SDK_INT >= 30) {
            surface.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val body = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            val maxWidth = if (wide) 1020 else 500
            val gutter = dp(maxOf(20, (config.screenWidthDp - maxWidth) / 2))
            setPadding(gutter, dp(if (compact) 10 else 18), gutter, dp(if (compact) 12 else 24))
        }
        root.addView(body)
        fun column(): LinearLayout {
            if (!wide) return body
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                body.addView(this, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (body.childCount > 0) marginStart = dp(28)
                })
            }
        }
        val commands = column()
        val demo = column()
        with(commands) {
            with(row(0, stacked = false)) {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.manta)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, dp(if (compact) 60 else 72), dp(48))
                cell(heading(R.string.title, if (config.fontScale > 1.3f) 25 else 30))
                if (columnWidth >= 340 * config.fontScale) {
                    cell(label(R.string.on_device, 11, mint).apply {
                        letterSpacing = 0.08f
                        background = tile(Color.rgb(16, 60, 66))
                        setPadding(dp(11), dp(6), dp(11), dp(6))
                    }, 0f)
                }
            }
            with(row(if (compact) 10 else 16)) {
                cell(input)
                if (speak != null) cell(speak, 0f)
            }
            line(status)
            with(row(0)) {
                cell(preview)
                cell(confirm)
                cell(stop, 0.8f)
            }
            line(suggestion, 8)
            line(detail)
            line(timerRow, 12)
            with(row(if (compact) 10 else 16)) {
                cell(timer)
                cell(map, 1.2f)
                cell(day, 1.2f)
            }
            with(row(8)) {
                cell(catalog, 1.5f)
                cell(apps)
            }
            if (language != null) line(language, 8)
        }
        with(demo) {
            with(row(if (compact) 8 else 22)) {
                cell(heading(R.string.practice))
                cell(change, 0f)
            }
            with(row(6)) {
                cards.values.forEach { cell(it) }
            }
            with(row(12)) {
                for (id in listOf(R.string.where_tide, R.string.open_it, R.string.open_reef)) {
                    cell(button(id).apply { setOnClickListener { submit(context.getString(id)) } },
                        if (id == R.string.where_tide) 1.35f else 1f)
                }
            }
            line(heading(R.string.android_apps), if (compact) 12 else 22)
            if (!compact) line(label(R.string.shortcut_hint, 15, muted), 6)
            with(row(if (compact) 8 else 12)) {
                for ((title, target) in listOf(R.string.camera to Destination.CAMERA,
                    R.string.wifi to Destination.WIFI, R.string.settings to Destination.SETTINGS)) {
                    cell(button(title).apply { setOnClickListener { submit(target.example(context)) } })
                }
            }
        }
        if (choose != null) {
            demo.line(label(R.string.assistant_disclosure, 15, muted), if (compact) 12 else 24)
            demo.line(choose, 12)
        }
        ready(false)
    }

    fun keepStopVisible(needed: () -> Boolean) {
        val row = stop.parent as View
        val visible = Rect()
        surface.viewTreeObserver.addOnPreDrawListener {
            val pinned = needed() && (!row.getLocalVisibleRect(visible) || visible.height() < row.height)
            if (pinned == (pinnedStop.visibility == View.VISIBLE)) return@addOnPreDrawListener true
            pinnedStop.visibility = if (pinned) View.VISIBLE else View.GONE
            stop.visibility = if (pinned) View.INVISIBLE else View.VISIBLE
            false
        }
    }

    fun showAnswer(answer: String) {
        status.text = answerText(answer, mint)
    }

    fun ready(value: Boolean) {
        confirm.isEnabled = value
        confirm.isActivated = value
        preview.isActivated = !value
    }

    fun renderList(screen: Screen, point: Item?) {
        detail.visibility = View.GONE
        for ((item, view) in cards) {
            view.visibility = if (item in screen.visible) View.VISIBLE else View.GONE
            view.isSelected = item == point
        }
    }
}
