package dev.freedive

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

// Flattening a styled exponent can turn 10⁻² into subtraction.
private fun Spanned.hasAmbiguousFormatting(): Boolean =
    getSpans(0, length, CharacterStyle::class.java).any {
        val style = it.underlying
        style is SuperscriptSpan || style is SubscriptSpan ||
            style is StrikethroughSpan || style is ReplacementSpan
    }

internal fun selectionAnswer(request: Intent): String? {
    if (request.action != Intent.ACTION_PROCESS_TEXT || request.type != "text/plain" ||
        request.data != null || request.clipData != null || request.selector != null ||
        request.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null

    val text = try {
        val value = request.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: return null
        if (value.length !in 1..120) return null
        if (value is Spanned && value.hasAmbiguousFormatting()) return null
        value.toString().trim(' ')
    } catch (_: RuntimeException) {
        return null
    }
    return convertSelectedUnits(text) ?: calculate(text)
}

class SelectionActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        val answer = if (state == null) selectionAnswer(intent) else null
        setIntent(Intent())
        if (state != null) return finish()
        showAnswer(answer)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finish()
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()

    private fun showAnswer(answer: String?) {
        val mint = Color.rgb(119, 235, 208)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(16), dp(22), dp(20))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 30) {
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            setText(R.string.selection_action)
            val icon = getDrawable(R.drawable.dive)?.apply { setBounds(0, 0, dp(40), dp(40)) }
            setCompoundDrawablesRelative(icon, null, null, null)
            gravity = Gravity.CENTER_VERTICAL
            textSize = 17f
            setTextColor(mint)
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        content.addView(TextView(this).apply {
            id = R.id.selection_answer
            text = answer ?: getString(R.string.selection_unsupported)
            isSaveEnabled = false
            textSize = if (answer == null) 21f else 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(10))
        })
        content.addView(TextView(this).apply {
            setText(if (answer == null) R.string.selection_examples else R.string.selection_note)
            textSize = 16f
            setTextColor(Color.rgb(171, 197, 209))
            setPadding(0, 0, 0, dp(22))
        })
        body.addView(ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        body.addView(Button(this).apply {
            id = R.id.selection_close
            setText(R.string.close)
            isAllCaps = false
            minHeight = dp(50)
            background = RippleDrawable(ColorStateList.valueOf(0x33061620), GradientDrawable().apply {
                setColor(mint)
                cornerRadius = dp(15).toFloat()
            }, null)
            setTextColor(getColor(R.color.ocean))
            setOnClickListener { finish() }
        }, MATCH_PARENT, WRAP_CONTENT)
        setContentView(body)
        window.setBackgroundDrawable(GradientDrawable().apply {
            setColor(getColor(R.color.ocean))
            setStroke(dp(1), Color.rgb(55, 92, 106))
            cornerRadius = dp(22).toFloat()
        })
        window.decorView.clipToOutline = true
        window.setLayout(dp((resources.configuration.screenWidthDp - 32).coerceIn(1, 460)), WRAP_CONTENT)
    }
}
