package dev.freedive

private val continuation = Regex(
    """(?:please )?(?:continue|resume) (?:what you were doing|(?:the |that |my )?(?:previous )?task)[.!]?""",
    RegexOption.IGNORE_CASE
)
internal fun String.resumesTask() = continuation.matches(this)

private val here = Regex(
    """(?:(?:can|could|would) you )?(?:please )?(?:proceed|continue|go ahead) (?:here|on this (?:screen|page))[.?!]?|""" +
        """(?:请)?在(?:这|当前)(?:一页|页|页面|屏幕)(?:上)?继续[。！]?""", RegexOption.IGNORE_CASE
)
internal fun String.proceedsHere() = here.matches(this)

private val explanationOfInterruption = Regex(
    """(?:(?:can|could|would) you )?(?:(?:please )?(?:tell me |explain ))?(?:why(?: (?:that happened|did (?:you|it) stop))?|what happened)[.?!]?""",
    RegexOption.IGNORE_CASE
)

internal fun String.asksAboutInterruption() = explanationOfInterruption.matches(this)

// An unrelated completed request ends the interrupted objective.
internal fun PreviousExchange.interruptedTask(): PreviousExchange? {
    val task = (earlier + this).lastOrNull {
        it.status != ExchangeStatus.COMPLETE || !it.answeredAside && !it.goal.asksAboutInterruption()
    }
    return task?.takeIf { it.status == ExchangeStatus.INTERRUPTED && !it.goal.resumesTask() }
}

private val question = Regex(
    """^(?:is|are|am|was|were|has|have|had|does|did|can i|can we|could i|could we|may i|do i|do we|do you know)\b|""" +
        """^(?:请问)?(?:是否|有没有|我可以)|^¿?(?:puedo|podemos|hay)\b""", RegexOption.IGNORE_CASE
)
internal fun String.isQuestion() = question.containsMatchIn(this)

// An immediate button change cannot establish a deadline, duration or future condition.
private val timing = Regex(
    """\b(?:if|unless|when|whenever|once|before|after|until|later|tomorrow|tonight|at|during|between|""" +
        """every|next (?:week|month)|this (?:morning|evening|afternoon)|seconds|minutes?|hours?|days?|""" +
        """(?:in|for) (?:a|one) second|mañana|después|demain|après|morgen|später)\b|""" +
        """\b\d+\s*(?:s|secs?|m|mins?|h|hrs?|am|pm)\b|明天|今晚|分钟|小时|如果|之后|以后|直到""",
    RegexOption.IGNORE_CASE
)

internal fun String.hasTimingCondition() = timing.containsMatchIn(controlLiteral.replace(this, " "))

internal fun String.requestsCurrentControl(): Boolean {
    if (riskyControl() || requestsChange() || hasTimingCondition() || referenceAction() != null) return false
    val step = controlSteps(this)?.singleOrNull() ?: return false
    val argument = if (step is ControlStep.Tap) step.label else this
    if (placeScope.containsMatchIn(controlLiteral.replace(argument, " "))) return false
    return when (step) {
        is ControlStep.Tap -> !step.hold && step.label.safeActionLabel() && !step.label.sensitiveAction()
        is ControlStep.Point, is ControlStep.Scroll, is ControlStep.ScrollUntil, ControlStep.Inspect -> true
        else -> false
    }
}

internal val placeScope = Regex("""\b(?:in|inside|under|within|from|on)\b|在""", RegexOption.IGNORE_CASE)

private val location = Regex("""(?:in|on|using) (.+)""", RegexOption.IGNORE_CASE)
internal fun String.leadingDestination() = location.matchEntire(this)?.groupValues?.get(1)?.takeIf(::validAppName)

private val typeInstruction = Regex("""\b(?:type|enter|input)\b|输入""", RegexOption.IGNORE_CASE)
internal fun String.requestsTyping(value: String): Boolean {
    val verb = typeInstruction.find(controlLiteral.replace(this) { " ".repeat(it.value.length) }) ?: return false
    val remainder = drop(verb.range.last + 1)
    val quoted = controlLiteral.find(remainder)?.value
    return if (quoted != null) quoted.drop(1).dropLast(1) == value else remainder.supplies(value)
}

internal fun String.namesSearchDestination(name: String, query: String): Boolean {
    if (contains("在${name}中") || contains("在${name}内")) return true
    val place = indexOf(name, ignoreCase = true)
    if (place < 0 || query.isBlank()) return false
    val suffix = drop(place + name.length).trim(' ', '.', '?', '!', '。')
    return suffix.equals(query, true) && take(place).trimEnd().endsWith("search", true)
}
