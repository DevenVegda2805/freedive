package dev.freedive

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.time.LocalDate
import kotlin.math.roundToInt

internal object VoicePreference {
    var language = SpeechLanguage.DEVICE
}

private val Context.chinese get() = resources.configuration.locales[0].language == "zh"

internal fun Destination.example(context: Context) =
    if (context.chinese) "打开$chineseName" else "Open $title"

internal fun PhoneTask.displayName(context: Context) = when (this) {
    is Destination -> if (context.chinese) chineseName else title
    is MapSearch -> context.getString(R.string.map)
    is CalendarDay -> context.getString(R.string.day)
}

internal class CommandDialogs(
    private val activity: Activity,
    private val submit: (String) -> Unit
) {
    private var current: Dialog? = null
    private val zh get() = activity.chinese
    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()

    fun dismiss() {
        current?.dismiss()
        current = null
    }

    private fun show(dialog: Dialog) {
        dismiss()
        current = dialog
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnDismissListener { if (current === dialog) current = null }
        dialog.show()
        dialog.window?.apply {
            val width = minOf(540, activity.resources.configuration.screenWidthDp - 32)
            setLayout(dp(width), WRAP_CONTENT)
            setBackgroundDrawable(GradientDrawable().apply {
                setColor(Color.rgb(12, 34, 46))
                setStroke(dp(1), Color.rgb(49, 81, 96))
                cornerRadius = dp(22).toFloat()
            })
            decorView.clipToOutline = true
        }
    }

    private fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(12), dp(22), 0)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    private fun field(hint: Int, viewId: Int) = EditText(activity).apply {
        id = viewId
        setHint(hint)
        setSingleLine()
        minHeight = dp(52)
        isSaveEnabled = false
        setTextColor(Color.WHITE)
        setHintTextColor(Color.rgb(171, 197, 209))
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
    }

    fun catalog() {
        val content = column()
        val query = field(R.string.catalog_hint, R.id.catalog_query)
        content.addView(query)
        content.addView(TextView(activity).apply {
            setText(R.string.catalog_help)
            setPadding(0, dp(4), 0, dp(10))
        })
        val results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val list = ScrollView(activity).apply { addView(results) }
        content.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        val empty = TextView(activity).apply {
            setText(R.string.catalog_empty)
            setPadding(0, dp(12), 0, dp(12))
        }
        val rows = mutableListOf<Pair<View, String>>()
        val dialog = AlertDialog.Builder(activity).setTitle(R.string.catalog_title).setView(content)
            .setNegativeButton(R.string.close, null).create()
        fun add(english: String, chinese: String, aliases: String = "") {
            val example = if (zh) chinese else english
            val row = Button(activity, null, android.R.attr.borderlessButtonStyle).apply {
                isAllCaps = false
                text = example
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(8), dp(2), dp(8))
                setTextColor(Color.WHITE)
                textSize = 17f
                minHeight = dp(50)
                setOnClickListener {
                    if (current !== dialog || !dialog.isShowing) return@setOnClickListener
                    dismiss()
                    submit(example)
                }
            }
            results.addView(row, MATCH_PARENT, WRAP_CONTENT)
            rows.add(row to "$english $chinese $aliases")
        }
        add("Set a timer for 5 minutes", "倒计时5分钟", "countdown timer 计时器")
        add("Convert 5 miles to km", "把5英里换成公里", "distance units convert length 换算 长度")
        add("72 F to C", "72华氏度转摄氏度", "temperature fahrenheit celsius 温度")
        add("Search maps for Tide Park", "在地图上搜索潮汐公园", "place 地点")
        val tomorrow = LocalDate.now().plusDays(1)
        add("Open calendar on $tomorrow", "打开日历 $tomorrow", "date 日期")
        for (destination in Destination.entries) {
            add("Open ${destination.title}", "打开${destination.chineseName}", destination.aliases.joinToString(" "))
        }
        add("Where is Tide?", "Tide 在哪？", "find 潮汐")
        add("Open Reef", "打开 Reef", "珊瑚礁")
        results.addView(empty.apply { visibility = View.GONE })
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val key = s.toString().trim()
                var any = false
                for ((row, names) in rows) {
                    val match = names.contains(key, ignoreCase = true)
                    row.visibility = if (match) View.VISIBLE else View.GONE
                    any = any || match
                }
                empty.visibility = if (any) View.GONE else View.VISIBLE
                list.scrollTo(0, 0)
            }
        })
        show(dialog)
    }

    fun date() {
        val today = LocalDate.now()
        val dialog = DatePickerDialog(activity, null, today.year, today.monthValue - 1, today.dayOfMonth)
        dialog.setOnDateSetListener { _, year, month, day ->
            if (current !== dialog || !dialog.isShowing) return@setOnDateSetListener
            val date = LocalDate.of(year, month + 1, day)
            dismiss()
            submit(if (zh) "打开日历 $date" else "Open calendar on $date")
        }
        show(dialog)
    }

    fun place() = argument(false)
    fun timer() = argument(true)

    private fun argument(timer: Boolean) {
        val content = column()
        val input = field(if (timer) R.string.duration else R.string.place, R.id.argument)
        content.addView(input)
        // A floating EditText error can cover Preview and Cancel on Android 8.
        val message = TextView(activity).apply {
            id = R.id.argument_error
            setText(if (timer) R.string.duration_error else R.string.place_error)
            setTextColor(Color.rgb(255, 178, 179))
            setPadding(dp(4), dp(4), dp(4), dp(8))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        content.addView(message)
        input.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                if (message.visibility == View.VISIBLE) {
                    info.isContentInvalid = true
                    info.error = message.text
                }
            }
        })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                message.visibility = View.GONE
            }
        })
        val units = Spinner(activity)
        if (timer) {
            input.inputType = InputType.TYPE_CLASS_NUMBER
            val labels = listOf(R.string.seconds, R.string.minutes, R.string.hours).map(activity::getString)
            units.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, labels)
            units.setSelection(1)
            content.addView(units, MATCH_PARENT, dp(54))
            content.addView(TextView(activity).apply { setText(R.string.timer_disclosure) })
        }
        val dialog = AlertDialog.Builder(activity).setTitle(if (timer) R.string.timer else R.string.map)
            .setView(ScrollView(activity).apply { addView(content) })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.preview, null).create()
        fun accept() {
            if (current !== dialog || !dialog.isShowing) return
            val value = input.text.toString().trim()
            val text = if (timer) {
                val unit = units.selectedItemPosition
                if (zh) "倒计时$value" + listOf("秒", "分钟", "小时")[unit]
                else "Set a timer for $value " + listOf("seconds", "minutes", "hours")[unit]
            } else if (zh) "在地图上搜索$value" else "Search maps for $value"
            val parsed = parseCommand(text)
            val valid = if (timer) parsed is Command.Timer else
                parsed is Command.Launch && (parsed.destination as? MapSearch)?.place == value
            if (valid) {
                dismiss()
                submit(text)
            } else {
                message.visibility = View.VISIBLE
            }
        }
        show(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { accept() }
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) {
                accept()
                true
            } else false
        }
    }

    fun languageName() = when (VoicePreference.language) {
        SpeechLanguage.DEVICE -> activity.getString(R.string.voice_default)
        SpeechLanguage.ENGLISH -> "English (US)"
        SpeechLanguage.MANDARIN -> "普通话"
    }

    fun language(available: Boolean, changed: () -> Unit) {
        val names = arrayOf(activity.getString(R.string.voice_default), "English (US)", "普通话")
        val title = TextView(activity).apply {
            setText(if (available) R.string.voice_available else R.string.voice_absent)
            textSize = 16f
            setPadding(dp(24), dp(20), dp(24), dp(12))
        }
        show(AlertDialog.Builder(activity).setCustomTitle(title)
            .setSingleChoiceItems(names, VoicePreference.language.ordinal) { dialog, index ->
                if (current !== dialog || current?.isShowing != true) return@setSingleChoiceItems
                VoicePreference.language = SpeechLanguage.entries[index]
                dismiss()
                changed()
            }.setNegativeButton(android.R.string.cancel, null).create())
    }
}
