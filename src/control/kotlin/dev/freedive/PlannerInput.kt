package dev.freedive

import dev.freedive.ControlStep.*
import java.text.Normalizer

private val privateData = Regex("""@|://|\p{N}(?:[ .()\-]*\p{N}){3}|\b(?:api[ _-]?key|bearer)\b""", RegexOption.IGNORE_CASE)
private val mixedWord = Regex("""[a-z][\u0370-\u052f]|[\u0370-\u052f][a-z]""")
private val spaces = Regex("""\p{Z}+""")

internal fun containsPlannerLiteral(goal: String, text: String) =
    controlLiteral.findAll(goal).any { it.value.drop(1).dropLast(1) == text }

private val veto = Regex(
    """\b(?:no|not|never|don['’]?t|except|without|or|cancel|stop|ignore|override|forget|scratch|""" +
        """never ?mind|changed my mind|instead|pas|jamais|nunca|nicht|oder|""" +
        """wait for|espera|attends|warte auf)\b|等待|等到|(?:を|が表示されるまで)待(?:つ|って)""" +
        """|不要|别|不想|取消|忽略|算了|撤销|撤回|改主意|除了|或|还是|しない|やめて"""
)
private val externalAction = Regex(
    """\b(?:send|share|delete|install|uninstall|pay|buy|transfer|approve|grant|publish|call)\b""" +
        """|发送|发给|分享|删除|安装|卸载|支付|付款|购买|转账|授权|拨打"""
)
private val multiple = Regex("""\b(?:and|then|also|before|after|followed by)\b|→|->|然后|接着|之后|再|同时|和|以及""")
private val namedNavigation = Regex(
    """\b(?:open|launch|(?:go|jump|navigate|switch(?: over)?|(?:take|bring|get) me) (?:in)?to|""" +
        """(?:bring|pull) up|turn on|turn off|toggle|i want to (?:see|use)|show me|find)\b""" +
        """|打开|启动|进入|带我去|调出|关闭|切换?[到至]|前往|跳到|转到|我想(?:看|用)|在哪|找到"""
)

private val locationQuestion = Regex(
    """^(?:where (?:do i|can i|is|are)|how (?:do|can) i (?:find|get to|reach)|""" +
        """(?:please )?(?:can|could|would) you (?:please )?(?:show|take|help) me|""" +
        """i(?:['’]d| would) like to (?:see|find|visit))\b""" +
        """|^(?:请问|请|麻烦)?(?:能不能|可以|能否|怎么|如何|哪里|在哪|我想知道|帮我找|帮我看)"""
)
private val englishContext = Regex(
    """\b(?:the|that|this|my|your|please|i|we|you|they|have|has|had|already|skip|stay|leave|""" +
        """set|put|make|use|change|turn|switch|connect|pair|reset|take|play|show|""" +
        """settings|phone|screen|manager|apps|contacts|alarm|storage)\b"""
)
private val han = Regex("""\p{IsHan}""")
private val kana = Regex("""[\p{IsHiragana}\p{IsKatakana}]""")

private fun normalizedGoal(text: String) =
    spaces.replace(Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase().trim(), " ")

internal fun ParsedRequest.canShare(withLabels: Boolean): Boolean {
    val normalized = normalizedGoal(text)
    if (privateControl(normalized) || privateData.containsMatchIn(normalized) || mentionsNumberedTarget(normalized)) {
        return false
    }
    // Only quotes recognized in the original goal delimit literal data.
    val instruction = if (withLabels) normalizedGoal(controlLiteral.replace(text, " ")) else normalized
    if (instruction.none(Char::isLetter) || mixedWord.containsMatchIn(instruction) ||
        chineseStop.containsMatchIn(instruction) ||
        veto.containsMatchIn(instruction) || externalAction.containsMatchIn(instruction)) return false
    if (command is Command.Launch) return command.destination is Destination
    if (command is Command.Timer || command == Command.FollowUp || isMapRequest(text) || isAppRequest(text)) return false
    val local = controlSteps(text)
    if (local?.any { it is WaitFor || it is ReadRow || it is Search || it is ScrollUntil } == true) return false
    if (local != null) return withLabels
    // In “Role para baixo”, para is a preposition.
    if (containsTranslatedStop(instruction)) return false
    if (suggestCommand { false } != null) return true
    if (command != null) return withLabels && command is Command.Guide

    // A failed navigation request must not turn into a guess, even with screen access.
    if (namedNavigation.containsMatchIn(instruction) || Destination.entries.any {
        it.title.equals(normalized, true) || it.chineseName == normalized || normalized in it.aliases
    }) return false
    if (withLabels) return true
    if (multiple.containsMatchIn(instruction)) return false

    // An action like pairing a device cannot be fulfilled by opening a settings page.
    val familiar = englishContext.containsMatchIn(normalized) ||
        (han.containsMatchIn(normalized) && !kana.containsMatchIn(normalized))
    return !familiar || locationQuestion.containsMatchIn(normalized)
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
    if (steps.any { it is WaitFor || it is Numbered || it is ReadRow || it is Search || it is ScrollUntil }) return invalid
    if (labels.isEmpty() && steps.singleOrNull() !is Open) return invalid
    val parsed = ParsedRequest(goal)
    if (labels.isNotEmpty() && steps.any { it is Open } && !parsed.canShare(false)) return invalid
    val expected = when (val command = parsed.command) {
        is Command.Guide -> listOf(Point(command.name))
        else -> controlSteps(goal) ?: suggestCommand(goal) { false }?.let(::controlSteps) ?: return this
    }
    if (steps.size != expected.size || steps.indices.any { !steps[it].matches(expected[it]) }) return invalid
    return this
}
