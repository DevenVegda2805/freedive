package dev.freedive

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.roundToInt

internal object VoicePreference {
    var language = SpeechLanguage.DEVICE
}

internal class CommandDialogs(private val activity: Activity) {
    private var current: Dialog? = null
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
