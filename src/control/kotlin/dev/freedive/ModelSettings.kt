package dev.freedive

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import java.math.BigDecimal
import java.math.RoundingMode

internal data class TokenRates(val input: BigDecimal, val output: BigDecimal) {
    fun price(usage: PlannerUsage): String {
        val value = (input * usage.promptTokens.toBigDecimal() + output * usage.completionTokens.toBigDecimal())
            .movePointLeft(6)
        return when {
            value.signum() == 0 -> "USD 0"
            value < BigDecimal("0.000001") -> "< USD 0.000001"
            else -> "USD " + value.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }
    }

    companion object {
        private val rate = Regex("""[0-9]{1,7}(?:[.,][0-9]{1,6})?""")
        fun parse(input: String, output: String): TokenRates? {
            fun number(text: String) = text.trim().takeIf(rate::matches)?.replace(',', '.')?.toBigDecimal()
            return TokenRates(number(input) ?: return null, number(output) ?: return null)
        }
    }
}

internal class ModelSession(val config: PlannerConfig, val rates: TokenRates?) {
    companion object {
        @Volatile var current: ModelSession? = null
    }

    fun quote(context: Context) = if (rates == null) context.getString(R.string.model_unknown)
        else context.getString(R.string.model_estimate, rates.price(PlannerUsage(1000, 250)), PLANNER_MAX_TOKENS)

    fun usage(context: Context, usage: PlannerUsage?): String {
        if (usage == null) return context.getString(R.string.model_no_usage)
        val cost = if (rates == null) context.getString(R.string.model_unknown)
            else context.getString(R.string.model_cost_result, rates.price(usage))
        return context.getString(R.string.model_usage, usage.promptTokens, usage.completionTokens, cost)
    }
}

internal fun PlannerResult.problem(): Int? = when (error) {
    PlannerError.REFUSED -> R.string.model_refused
    PlannerError.INVALID_INPUT -> R.string.model_invalid
    PlannerError.CANCELLED -> R.string.model_cancelled
    PlannerError.TIMEOUT -> R.string.model_timeout
    PlannerError.NETWORK -> R.string.model_connection
    PlannerError.HTTP -> R.string.model_http
    PlannerError.INVALID_REPLY -> R.string.model_format
    null -> if (steps.isEmpty()) R.string.model_declined else null
}

internal fun EditText.onEdit(changed: () -> Unit) {
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = changed()
    })
}

class ModelSettings : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ControlService.connected?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        with(ControlViews(this)) {
            val previous = ModelSession.current
            val url = field(R.string.model_url_hint, R.id.model_url).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setText(previous?.config?.baseUrl.orEmpty())
            }
            val name = field(R.string.model_id_hint, R.id.model_id).apply {
                setText(previous?.config?.model.orEmpty())
            }
            val noThinking = check(R.string.model_no_thinking, R.id.model_short).apply {
                isChecked = previous?.config?.noThinking == true
            }
            val key = field(R.string.model_key_hint, R.id.model_token).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setText(previous?.config?.token.orEmpty())
            }
            fun price(hint: Int, id: Int, default: BigDecimal?) = field(hint, id).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(default?.toPlainString().orEmpty())
            }
            val input = price(R.string.model_in, R.id.model_input_rate, previous?.rates?.input)
            val output = price(R.string.model_out, R.id.model_output_rate, previous?.rates?.output)
            val note = label(size = 15, color = mint).apply {
                id = R.id.model_quote
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            fun rates() = TokenRates.parse(input.text.toString(), output.text.toString())
            fun blank() = input.text.isBlank() && output.text.isBlank()
            fun preview() {
                val rates = rates()
                note.text = when {
                    blank() -> getString(R.string.model_unknown)
                    rates == null -> getString(R.string.model_bad_rates)
                    else -> getString(R.string.model_estimate, rates.price(PlannerUsage(1000, 250)), PLANNER_MAX_TOKENS)
                }
            }
            fun resetModelOptions() {
                noThinking.isChecked = false
                input.text.clear()
                output.text.clear()
            }
            url.onEdit {
                key.text.clear()
                resetModelOptions()
            }
            name.onEdit(::resetModelOptions)
            input.onEdit(::preview)
            output.onEdit(::preview)
            preview()
            val apply = button(R.string.model_use, R.id.model_apply, mint).apply {
                setOnClickListener {
                    val config = PlannerConfig(url.text.toString().trim(), name.text.toString().trim(),
                        key.text.toString(), noThinking.isChecked)
                    val rates = rates()
                    if (!config.isValid || listOf(url, name, key).any { it.text.hasAmbiguousFormatting() }) {
                        note.setText(R.string.model_bad_config)
                    } else if (!blank() && rates == null) {
                        note.setText(R.string.model_bad_rates)
                    } else {
                        ModelSession.current = ModelSession(config, rates)
                        key.text.clear()
                        finish()
                    }
                }
            }
            val forget = button(R.string.model_forget, R.id.model_reset).apply {
                visibility = if (previous == null) View.GONE else View.VISIBLE
                setOnClickListener {
                    ModelSession.current = null
                    key.text.clear()
                    finish()
                }
            }
            setContentView(page {
                line(title(R.string.model_title, 28), 0)
                line(label(R.string.model_disclosure))
                line(label(R.string.model_address, 15, mint), 20)
                line(url)
                line(label(R.string.model_url_local, 14))
                line(label(R.string.model_identifier, 15, mint), 16)
                line(name)
                line(noThinking, 2)
                line(label(R.string.model_key, 15, mint), 16)
                line(key)
                line(label(R.string.model_memory, 14))
                line(title(R.string.model_rates, 19), 20)
                line(label(R.string.model_rate_hint, 15))
                row(input, output, stack = compact)
                line(note)
                line(apply, 16)
                line(forget)
            })
        }
    }
}
