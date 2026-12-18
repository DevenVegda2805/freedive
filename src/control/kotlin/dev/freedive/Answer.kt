package dev.freedive

internal const val ANSWER_LIMIT = 480

private val asksQuestion = Regex(
    """^(?:please\s+)?(?:(?:can|could|would|will) you\s+)?""" +
        """(?:what|why|how|when|where|which|whose|who|whom|is|are|does|do|did|can|could|would|should|""" +
        """explain|describe|summari[sz]e|compare|define|translate|answer|tell me|teach me|give me)\b|""" +
        """^(?:请|请你|帮我)?(?:解释|总结|描述|比较|翻译|告诉我)|什么|为什么|如何|怎么|多少|吗[？?]?$""",
    RegexOption.IGNORE_CASE
)
private val asksForAction = Regex(
    """^(?:please\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?""" +
        """(?:$NAVIGATION_VERB|(?:show|view)(?=\s+.*\btab\b)|launch|bring up|press|search|find|look up|""" +
        """type|enter|scroll|take me|draw|sketch|set|start|stop)\b|""" +
        """\b(?:in|using|with) (?:the )?calculator\b|^(?:请|请你|帮我)?先?(?:打开|启动|切换|选择|转到|搜索|点击|输入|画)""",
    RegexOption.IGNORE_CASE
)
private val followUp = Regex(
    """\b(?:and|then)\s+(?=(?:what|why|how|when|where|which|who|explain|describe|summari[sz]e|compare|""" +
        """translate|tell me|teach me)\b)|然后(?=解释|描述|总结|告诉我|比较|翻译)""",
    RegexOption.IGNORE_CASE
)

// A reply is a note, never proof that a requested action succeeded.
internal fun canAnswer(goal: String, progressed: Boolean = false): Boolean {
    if (asksForAction.containsMatchIn(goal)) return progressed && followUp.containsMatchIn(goal)
    return asksQuestion.containsMatchIn(goal) || goal.endsWith('?') || goal.endsWith('？')
}

internal val privateAnswer = Regex("""@|://|\bwww\.|\p{N}(?:[ .()\-]*\p{N}){5}""", RegexOption.IGNORE_CASE)

internal fun validAnswerText(text: String): Boolean {
    if (text.length !in 1..ANSWER_LIMIT || text != text.trim() || text.count { it == '\n' } > 3) return false
    val line = text.replace('\n', ' ')
    return line.isVisibleValue(ANSWER_LIMIT) && !privateControl(line) && !privateAnswer.containsMatchIn(line)
}

internal fun isValidAnswer(action: AgentAction.Answer, screen: AgentScreen?): Boolean {
    if (!validAnswerText(action.text) || screen?.source?.requiresPerson() == true) return false
    val anchor = action.anchor ?: return true
    val row = screen?.item(anchor) ?: return false
    val target = row.target
    return target.available && !target.editor && target.label == row.label &&
        target.right > target.left && target.bottom > target.top
}
