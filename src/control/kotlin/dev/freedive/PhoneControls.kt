package dev.freedive

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged

private const val DENIED = "off_limits"
internal fun Context.pipAllows(pkg: String) = pkg !in pipOptions.getStringSet(DENIED, emptySet()).orEmpty()
internal val Context.pipPace: Long get() = when (pipOptions.getInt("pace", 0)) {
    1 -> 350L
    2 -> 900L
    else -> 0L
}

internal fun Activity.pipChoice(title: Int, labels: List<Int>, key: String, done: () -> Unit) {
    val dialog = AlertDialog.Builder(this)
        .setTitle(title)
        .setSingleChoiceItems(labels.map { getString(it) }.toTypedArray(), pipOptions.getInt(key, 0)) { dialog, index ->
            dialog.dismiss()
            if (pipOptions.getInt(key, 0) != index) {
                pipOptions.edit { putInt(key, index) }
                done()
            }
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
    with(ControlViews(this)) {
        dialog.window?.setBackgroundDrawable(InsetDrawable(shape(ink, 26), dp(14)))
    }
}

class PhoneControls : PipSettingsPage() {
    private val ui by lazy { ControlViews(this) }
    private val paces = listOf(R.string.pip_pace_fast, R.string.pip_pace_medium, R.string.pip_pace_slow)
    private var installed = emptyList<LaunchableApp>()
    private lateinit var apps: LinearLayout
    private var filter = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        with(ui) {
            apps = column()
            val entry = field(R.string.pip_app_filter, View.generateViewId()).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                doAfterTextChanged {
                    filter = it.toString().trim()
                    showApps()
                }
            }
            val place = option(R.string.pip_places, R.string.pip_main_screen, R.drawable.model_device,
                R.drawable.model_next)
            fun status() {
                place.text = itemText(R.string.pip_places, pipDisplayLabel)
            }
            status()
            place.setOnClickListener { choosePipDisplay { status() } }
            val pace = option(R.string.pip_pace, paces[pipOptions.getInt("pace", 0)], R.drawable.pip_tools,
                R.drawable.model_next).apply {
                setOnClickListener {
                    pipChoice(R.string.pip_pace, paces, "pace") {
                        text = itemText(R.string.pip_pace, getString(paces[pipOptions.getInt("pace", 0)]))
                    }
                }
            }
            setContentView(page {
                header(R.string.pip_phone_settings) { finish() }
                line(place, 18)
                line(pace)
                section(R.string.pip_app_access)
                line(label(R.string.pip_allowed_detail, 14))
                line(entry, 14)
                line(apps, 0)
            })
        }
        Thread {
            val list = AppDirectory(applicationContext) { label, pkg ->
                controlApp(pkg, packageName) && label.isVisibleValue(80)
            }.entries().distinctBy { it.packageName }
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    installed = list
                    showApps()
                }
            }
        }.start()
    }

    private fun showApps() = with(ui) {
        apps.removeAllViews()
        for (app in installed) {
            val pkg = app.packageName
            if (!app.label.contains(filter, true) && !pkg.contains(filter, true)) continue
            apps.line(Switch(context).apply {
                typeface = font
                textSize = 16f
                text = itemText(app.label, pkg)
                setTextColor(primaryText)
                switchPadding = dp(8)
                background = ripple(card, 20)
                setPadding(dp(16), dp(13), dp(16), dp(13))
                filterTouchesWhenObscured = true
                isSaveEnabled = false
                isChecked = pipAllows(pkg)
                setOnCheckedChangeListener { _, enabled ->
                    val excluded = pipOptions.getStringSet(DENIED, emptySet()).orEmpty()
                    pipOptions.edit { putStringSet(DENIED, if (enabled) excluded - pkg else excluded + pkg) }
                    if (!enabled) ControlService.connected?.hide()
                }
            })
        }
    }
}
