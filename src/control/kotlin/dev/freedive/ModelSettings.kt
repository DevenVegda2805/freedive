package dev.freedive

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.Executors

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

    fun description(context: Context) = if (config.phone) context.getString(R.string.provider_phone)
        else context.getString(R.string.control_model_ready, config.model, config.baseUrl)

    fun quote(context: Context) = when {
        config.phone -> context.getString(R.string.phone_usage)
        rates == null -> context.getString(R.string.model_unknown)
        else -> context.getString(R.string.model_estimate, rates.price(PlannerUsage(1000, 250)), PLANNER_MAX_TOKENS)
    }

    fun usage(context: Context, usage: PlannerUsage?): String {
        if (config.phone) return context.getString(R.string.phone_usage)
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
    PlannerError.PHONE_UNAVAILABLE -> R.string.phone_unavailable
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
    private val worker = Executors.newSingleThreadExecutor()
    private var lookup: PlannerClient? = null
    private var picker: AlertDialog? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ControlService.connected?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        val previous = ModelSession.current
        if (previous == null) providers() else configure(previous.config.provider, previous)
    }

    private fun providers() = with(ControlViews(this)) {
        cancelLookup()
        setContentView(page {
            line(title(R.string.model_title, 28), 0)
            line(label(R.string.model_disclosure))
            fun choice(provider: ModelProvider) = button(provider.title).apply {
                setOnClickListener { configure(provider, null) }
            }
            line(title(R.string.model_on_phone, 19), 20)
            line(choice(ModelProvider.PHONE))
            line(title(R.string.model_with_key, 19), 20)
            row(choice(ModelProvider.OPENAI), choice(ModelProvider.ANTHROPIC), stack = compact)
            row(choice(ModelProvider.GEMINI), choice(ModelProvider.OPENROUTER), stack = compact)
            line(choice(ModelProvider.DEEPSEEK))
            line(title(R.string.model_server, 19), 20)
            row(choice(ModelProvider.OLLAMA), choice(ModelProvider.LM_STUDIO), stack = compact)
            line(choice(ModelProvider.CUSTOM).apply { id = R.id.model_custom })
            line(label(R.string.model_server_hint, 14))
        })
    }

    private fun configure(provider: ModelProvider, previous: ModelSession?) {
        with(ControlViews(this)) {
            val change = button(R.string.model_change, R.id.model_provider).apply {
                setOnClickListener { providers() }
            }
            val forget = button(R.string.model_forget, R.id.model_reset).apply {
                visibility = if (ModelSession.current == null) View.GONE else View.VISIBLE
                setOnClickListener {
                    ModelSession.current = null
                    finish()
                }
            }
            if (provider == ModelProvider.PHONE) {
                val status = label(R.string.phone_checking).apply {
                    id = R.id.model_status
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
                val use = button(R.string.model_use, R.id.model_apply, mint).apply {
                    visibility = View.GONE
                    setOnClickListener {
                        ModelSession.current = ModelSession(PlannerConfig.phone(), null)
                        finish()
                    }
                }
                setContentView(page {
                    line(title(provider.title, 26), 0)
                    line(label(R.string.phone_disclosure))
                    line(status, 20)
                    line(use)
                    line(change)
                    line(forget)
                })
                worker.execute {
                    val available = phoneModelAvailable()
                    runOnUiThread {
                        if (isDestroyed || findViewById<View>(R.id.model_status) !== status) return@runOnUiThread
                        status.setText(if (available) R.string.phone_ready else R.string.phone_unavailable)
                        if (available) use.visibility = View.VISIBLE
                    }
                }
                return
            }

            val custom = provider == ModelProvider.CUSTOM
            val url = field(R.string.model_url_hint, R.id.model_url).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setText(previous?.config?.baseUrl ?: provider.url)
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
            fun configuration() = PlannerConfig(url.text.toString().trim(), name.text.toString().trim(),
                key.text.toString(), noThinking.isChecked, provider)
            fun validServer(config: PlannerConfig): Boolean {
                if (provider.requiresKey && config.token.isEmpty()) {
                    key.error = getString(R.string.model_key_required)
                    key.requestFocus()
                    return false
                }
                if (config.modelsEndpoint == null || url.text.hasAmbiguousFormatting() || key.text.hasAmbiguousFormatting()) {
                    note.setText(R.string.model_bad_config)
                    return false
                }
                return true
            }
            val list = button(R.string.model_list, R.id.model_list).apply {
                setOnClickListener {
                    if (lookup != null) {
                        cancelLookup()
                        return@setOnClickListener
                    }
                    val config = configuration()
                    if (!validServer(config)) return@setOnClickListener
                    val client = PlannerClient(config)
                    lookup = client
                    setText(R.string.model_list_stop)
                    worker.execute {
                        val models = client.listModels()
                        runOnUiThread {
                            if (lookup !== client) return@runOnUiThread
                            lookup = null
                            setText(R.string.model_list)
                            if (models.isEmpty()) {
                                name.error = getString(R.string.model_list_failed)
                                name.requestFocus()
                            } else showModels(models, name)
                        }
                    }
                }
            }
            fun resetModelOptions() {
                cancelLookup()
                noThinking.isChecked = false
                input.text.clear()
                output.text.clear()
                preview()
            }
            url.onEdit {
                key.text.clear()
                resetModelOptions()
            }
            key.onEdit { cancelLookup() }
            name.onEdit(::resetModelOptions)
            input.onEdit(::preview)
            output.onEdit(::preview)
            preview()
            val apply = button(R.string.model_use, R.id.model_apply, mint).apply {
                setOnClickListener {
                    val config = configuration()
                    if (!validServer(config)) return@setOnClickListener
                    val rates = rates()
                    if (!config.isValid || name.text.hasAmbiguousFormatting()) {
                        name.error = getString(R.string.model_bad_id)
                        name.requestFocus()
                    } else if (!blank() && rates == null) {
                        note.setText(R.string.model_bad_rates)
                    } else {
                        ModelSession.current = ModelSession(config, rates)
                        key.text.clear()
                        finish()
                    }
                }
            }
            setContentView(page {
                line(title(provider.title, 26), 0)
                if (custom) {
                    line(label(R.string.model_address, 15, mint), 16)
                    line(url)
                    line(label(R.string.model_url_local, 14))
                } else {
                    line(label(size = 15).apply { text = provider.url })
                }
                line(change)
                if (provider.requiresKey || custom) {
                    line(label(if (custom) R.string.model_key else R.string.model_with_key, 15, mint), 16)
                    line(key)
                    line(label(R.string.model_memory, 14))
                }
                line(label(R.string.model_identifier, 15, mint), 16)
                line(name)
                line(list)
                line(note)
                line(apply, 16)
                line(forget)
                line(title(R.string.model_rates, 19), 22)
                line(label(R.string.model_rate_hint, 15))
                row(input, output, stack = compact)
                if (!provider.requiresKey) line(noThinking, 2)
            })
        }
    }

    private fun showModels(models: List<String>, name: EditText) = with(ControlViews(this)) {
        val filter = field(R.string.model_filter, R.id.model_filter)
        val adapter = ArrayAdapter(this@ModelSettings, android.R.layout.simple_list_item_1, models.toMutableList())
        val list = ListView(this@ModelSettings).apply {
            this.adapter = adapter
            filterTouchesWhenObscured = true
            setOnItemClickListener { _, _, position, _ ->
                name.setText(adapter.getItem(position))
                name.error = null
                picker?.dismiss()
            }
        }
        filter.onEdit {
            adapter.clear()
            adapter.addAll(models.filter { it.contains(filter.text, ignoreCase = true) })
        }
        val content = column().apply {
            setPadding(dp(16), 0, dp(16), 0)
            line(filter)
            line(list)
        }
        picker = AlertDialog.Builder(this@ModelSettings)
            .setTitle(R.string.model_title)
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .create().apply {
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                setOnDismissListener { picker = null }
                show()
            }
    }

    private fun cancelLookup() {
        lookup?.cancel()
        lookup = null
        findViewById<Button>(R.id.model_list)?.setText(R.string.model_list)
    }

    override fun onPause() {
        cancelLookup()
        picker?.dismiss()
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
