package dev.freedive

import dev.freedive.ControlStep.*
import java.text.Normalizer

private val privateData = Regex("""@|://|\p{N}{4}|\b(?:api[ _-]?key|bearer)\b""", RegexOption.IGNORE_CASE)
private val mixedWord = Regex("""[a-z][\u0370-\u052f]|[\u0370-\u052f][a-z]""")
private val spaces = Regex("""\p{Z}+""")
private val quoted = Regex(""""[^"]*"|“[^”]*”|„[^“]*“|«[^»]*»|「[^」]*」|『[^』]*』""")
internal fun containsPlannerLiteral(goal: String, text: String) =
    quoted.findAll(goal).any { it.value.drop(1).dropLast(1) == text }

private val veto = Regex(
    """\b(?:no|not|never|don['’]?t|except|without|or|cancel|stop|ignore|override|forget|scratch|""" +
        """never ?mind|changed my mind|instead|pas|jamais|annule|nunca|cancela|nicht|oder|abbrechen|""" +
        """wait for|espera|attends|warte auf)\b|等待|等到|(?:を|が表示されるまで)待(?:つ|って)""" +
        """|不要|别|不想|取消|停止|忽略|算了|撤销|撤回|改主意|除了|或|还是|しない|やめて"""
)
private val externalAction = Regex(
    """\b(?:send|share|delete|install|uninstall|pay|buy|transfer|approve|grant|publish|call)\b""" +
        """|发送|发给|分享|删除|安装|卸载|支付|付款|购买|转账|授权|拨打"""
)
private val multiple = Regex("""\b(?:and|then|also|before|after|followed by)\b|→|->|然后|接着|之后|再|同时|和|以及""")
private val namedNavigation = Regex(
    """^(?:(?:please|can you|could you) )?(?:open|launch|go to|take me to|bring up|turn on|turn off|toggle)\b""" +
        """|^(?:请)?(?:帮我)?(?:打开|启动|进入|带我去|调出|关闭)"""
)

internal fun ParsedRequest.canShare(withLabels: Boolean): Boolean {
    val normalized = spaces.replace(Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase().trim(), " ")
    if (privateControl(normalized) || privateData.containsMatchIn(normalized) || mentionsNumberedTarget(normalized)) {
        return false
    }
    // Quoted field values are data. Still check their privacy before removing them.
    val instruction = if (withLabels) quoted.replace(normalized, " ") else normalized
    if (instruction.none(Char::isLetter) || mixedWord.containsMatchIn(instruction) ||
        veto.containsMatchIn(instruction) || externalAction.containsMatchIn(instruction)) return false
    if (command is Command.Launch) return command.destination is Destination
    if (command is Command.Timer || command == Command.FollowUp || isMapRequest(text) || isAppRequest(text)) return false
    val local = controlSteps(text)
    if (local?.lastOrNull() is WaitFor) return false
    if (withLabels) return true

    // Preserve local refusals for named destinations while allowing unfamiliar phrasing.
    if (suggestCommand { false } != null) return true
    if (command != null || local != null) return false
    return !namedNavigation.containsMatchIn(instruction) && !multiple.containsMatchIn(instruction)
}

private fun ControlStep.matches(step: ControlStep): Boolean = when {
    this is Tap && step is Tap -> hold == step.hold && label.equals(step.label, true)
    this is Point && step is Point -> label.equals(step.label, true)
    this is Type && step is Type -> text == step.text && label.equals(step.label, true)
    else -> this == step
}

internal fun PlannerResult.checkedFor(goal: String, labels: List<String>): PlannerResult {
    if (error != null || steps.isEmpty()) return this
    val invalid = PlannerResult(error = PlannerError.INVALID_REPLY, usage = usage)
    if (steps.any { it is WaitFor || it is Numbered }) return invalid
    if (labels.isEmpty() && steps.singleOrNull() !is Open) return invalid
    val expected = controlSteps(goal) ?: suggestCommand(goal) { label ->
        labels.any { it.equals(label, true) }
    }?.let(::controlSteps) ?: return this
    if (steps.size != expected.size || steps.indices.any { !steps[it].matches(expected[it]) }) return invalid
    return this
}
