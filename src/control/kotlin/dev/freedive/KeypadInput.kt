package dev.freedive

private val arithmeticCommand = Regex("""(multiply|divide|add) (.+?) (by|and|to) (.+)""")
private val expressionKeys = Regex("""[0-9]+(?:\.[0-9]+)?(?:[-+×÷][0-9]+(?:\.[0-9]+)?)+""")
private val numeric = Regex("""-?(?:0|[1-9][0-9]{0,14})(?:\.[0-9]{1,12})?""")

private fun String.symbol(): String? = when (val word = lowercase()) {
    "×", "*", "times", "multiply", "multiplied by" -> "×"
    "÷", "/", "divide", "divided by" -> "÷"
    "-", "−", "minus" -> "-"
    "+", "plus", "add" -> "+"
    "=", "equals" -> "="
    ".", "decimal point" -> "."
    else -> word.takeIf { it.length == 1 && it[0] in '0'..'9' }
}

// Only an explicit expression in the user's request can authorize keypad entry.
internal fun String.keypadInput(): KeypadInput? {
    val words = trim().trimEnd('?', '!', '.').lowercase().removePrefix("please ")
    val command = arithmeticCommand.matchEntire(words)
    val request = if (command == null) words.removePrefix("work out ") else {
        val (verb, first, join, second) = command.destructured
        if ((verb == "add") == (join == "by")) return null
        first + (verb.symbol() ?: return null) + second
    }
    val calculation = parseCalculation(request) ?: return null
    val keys = calculation.equation.replace(" ", "")
    if (!calculation.exact || keys.length + 3 > AGENT_TURN_LIMIT || !expressionKeys.matches(keys)) return null
    return KeypadInput(keys, calculation.value)
}

internal data class KeypadState(val expression: String, val entered: String, val keyIds: Map<String, Int>) {
    val symbol get() = expression.getOrNull(entered.length)?.toString() ?: "=".takeIf { entered == expression }
    fun next() = keyIds[symbol]?.let { AgentAction.Tap(it) }
}

internal class KeypadInput(private val expression: String, private val value: java.math.BigDecimal) {
    private var entered = ""
    private var window: SelectionSource? = null
    private var output: ControlTarget? = null

    private fun keys(page: AgentScreen) = page.items.filter {
        it.target.isKeypadKey() && it.target.available && it.target.label == it.label &&
            !it.target.checkable && !it.target.hasDetails && it.target.clickAction == null &&
            it.target.listRow == null && it.target.mediaDescription == null
    }

    // A dial pad, a code prompt or a grid of unrelated digits cannot qualify.
    private fun layout(page: AgentScreen): KeypadState? {
        val screen = page.source
        if (screen.requiresPerson() || screen.searchField != null ||
            screen.targets.any { it.editorFocused || privateControl(it.label) } ||
            window?.let { it.windowId != screen.windowId || it.packageName != screen.packageName } == true) return null
        val symbols = mutableMapOf<String, Int>()
        for (item in keys(page)) {
            val symbol = item.label.symbol() ?: continue
            if (symbols.put(symbol, item.id) != null) return null
        }
        if (!"0123456789+-×÷=".all { it.toString() in symbols }) return null
        return KeypadState(expression, entered, symbols)
    }

    fun state(page: AgentScreen): KeypadState? {
        val rows = page.readouts()
        if (entered.isEmpty()) {
            // Never clear or append to the person's existing work.
            if (page.source.editorSizes.any { it > 0 } || rows.any {
                    it.label != "0" && it.label.any(Char::isDigit)
                }) return null
        } else if (output == null && !entered.endsWith('=') &&
            rows.count { it.label.normalized() == entered } != 1) return null
        return layout(page)
    }

    // The model selects a row. Check its symbol against the user's expression.
    fun accepts(page: AgentScreen, tap: AgentAction.Tap): Boolean {
        if (tap.finishOnSelection || output != null) return false
        return state(page)?.next() == tap
    }

    private fun AgentScreen.readouts() = items.map { it.target }.filter {
        it.label.isNotBlank() && it.caption == null && !it.editor && !it.clickable && !it.checkable &&
            it.available && it.listRow == null && it.mediaDescription == null
    }

    private fun String.normalized() = replace('−', '-').replace('*', '×').replace('/', '÷').replace(" ", "")

    fun record(before: AgentScreen, tap: AgentAction.Tap, after: AgentScreen): Boolean {
        if (!accepts(before, tap) || !before.source.sameApp(after.source) ||
            layout(after) == null || !after.hasUpdate(before, key = true)) return false
        val next = entered + (before.item(tap.id)?.label?.symbol() ?: return false)
        val old = before.readouts().map { it.label.normalized() }.toSet()
        val rows = after.readouts()
        val updated = rows.singleOrNull { it.label.normalized() == next && next !in old }
        val complete = next.removeSuffix("=") == expression
        val result = if (!complete) null else rows.singleOrNull { correct(it.label) }
            ?.takeUnless { it.label.normalized() in old }
        if (updated == null && result == null && (!complete || after.newOutput(before) == null)) return false
        window = SelectionSource(before.source.windowId, before.source.packageName)
        entered = next
        output = result
        return true
    }

    fun result(page: AgentScreen): String? = output?.takeIf { target ->
        state(page) != null && page.readouts().singleOrNull { correct(it.label) } == target
    }?.label

    fun checks(page: AgentScreen, quote: String): Boolean {
        return entered.removeSuffix("=") == expression && state(page) != null && correct(quote)
    }

    private fun correct(quote: String): Boolean {
        val text = quote.replace('−', '-')
        return numeric.matches(text) && text.toBigDecimal().compareTo(value) == 0
    }
}
