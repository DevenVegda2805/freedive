package dev.freedive

// These frames identify a question, not its answer. The title still has to bind to the current row.
private const val TIME = "(?:duration|runtime|run time|running time|playback time|track length)"
private const val ASK = "(?:(?:can|could|would) you +)?(?:please +)?"
private const val QUERY = "(?:tell me|give me|show me|what(?:['’]s| is))"
private val durationQuestions = listOf(
    """${ASK}how long (?:does|will) +(.+?) +(?:run|play|last)""",
    """$ASK$QUERY +(?:the +)?$TIME +(?:of|for) +(.+?)""",
    """$ASK$QUERY +(.+?)['’]s +$TIME""",
    """¿?(?:qu[eé] duraci[oó]n tiene|cu[aá]nto tiempo dura|cu[aá]l es la duraci[oó]n de) +(.+?)""",
    """(?:indique[- ]moi|quelle est) la dur[ée]e (?:de +|d['’])(.+?)""",
    """(?:was ist die (?:spielzeit|laufzeit) von|wie lange (?:läuft|spielt)) +(.+?)""",
    """(.+?) *(?:这首歌|这首曲子|這首歌|這首曲子) *(?:有)?(?:多长|多長)(?:时间|時間)?""",
    """(.+?)の(?:再生時間|演奏時間)を教えて(?:ください)?"""
).map { Regex(it, RegexOption.IGNORE_CASE) }

internal fun contextualDurationTitle(goal: String): String? {
    if (goal.length !in 1..MAX_GOAL) return null
    val question = goal.trim().trimEnd('?', '？', '.', '。', '!', '！').trimEnd()
    return durationQuestions.firstNotNullOfOrNull { it.matchEntire(question)?.groupValues?.get(1) }
}

// An exact title can contain these words; in that case quotes clarify that they are part of it.
internal val durationQualifier = Regex(
    """\b(?:by|from|feat(?:uring)?|version|versi[oó]n|remix|edition|live|cover|versus|skip|""" +
        """if|unless|until|rather|actually|abort|annule|lass es|en vivo|en direct|finalement|von|fassung|juste)\b|""" +
        """(?:版|翻唱|歌手|改成|等等|バージョン)|^(?:it|(?:this|that)(?: (?:one|song|track))?)$""",
    RegexOption.IGNORE_CASE
)
