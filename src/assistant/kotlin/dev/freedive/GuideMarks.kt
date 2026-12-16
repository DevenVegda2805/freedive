package dev.freedive

internal enum class InkShape { CIRCLE, POINT, UNDERLINE, WAVE, STAR, HEART }

internal data class GuideMark(val shape: InkShape, val label: String? = null)

private val punctuation = Regex("[.!?。！？]$")
private val polite = Regex(
    """^(?:(?:please|can you|could you) +(?=circle |point |underline |draw )|请 *(?=圈出|指向|给|画))""",
    RegexOption.IGNORE_CASE
)
private val targetedMarks = listOf(
    InkShape.CIRCLE to Regex("""(?:circle +|圈出 *)(.+)""", RegexOption.IGNORE_CASE),
    InkShape.POINT to Regex("""(?:point +to +|指向 *)(.+)""", RegexOption.IGNORE_CASE),
    InkShape.UNDERLINE to Regex("""underline +(.+)""", RegexOption.IGNORE_CASE),
    InkShape.UNDERLINE to Regex("""给 *(.+?) *画下划线""")
)

// These are single Settings labels. They still need an exact, unique screen match.
private val settingsLabels = setOf(
    "sound & vibration", "sound and vibration", "声音和振动", "显示设置",
    "network & internet", "network and internet", "网络和互联网",
    "date & time", "date and time", "日期和时间",
    "security & privacy", "security and privacy", "安全和隐私"
)
private val reference = setOf(
    "it", "this", "that", "them", "these", "those", "both", "all", "everything",
    "它", "它们", "这个", "那个", "这些", "那些", "全部", "所有"
)
private val extraRequest = Regex(
    """\b(and|or|also|then|next|after|before|while|except|without|not|no|never|don't|don’t|""" +
        """as +well +as|along +with|together +with|followed +by|plus|instead|rather +than|""" +
        """circle|point +to|underline|draw|click|press|start|set|install|grant|search +maps +for)\b""" +
        """|\btimer +(?:[0-9]|[a-z]+[- ])|在地图上搜索|地图搜索""" +
        """|&|和|与|跟|或|以及|还有|还要|然后|接着|另外|同时|顺便|再|并|不要|别|不|""" +
        """圈出|指向|画(?:一道|一颗)?(?:下划线|星星|爱心|波浪)|启动|倒计时|计时器|安装|授权"""
)

private fun markLabel(value: String): String? {
    val label = guideLabel(value) ?: return null
    if (label != value || isAppRequest(label) || isMapRequest(label) || guideCommand(label) != null) return null
    val key = label.lowercase()
    if (key in settingsLabels) return label
    if (key in reference || extraRequest.containsMatchIn(key) || suggestCommand(label) != null) return null
    return label
}

internal fun guideMark(text: String): GuideMark? {
    if (text.length !in 1..120 || text.any { it.isISOControl() }) return null
    val request = text.trim(' ').replaceFirst(punctuation, "").trimEnd(' ').replaceFirst(polite, "")
    when (request.lowercase()) {
        "draw a wave", "画波浪", "画波浪线", "画一道波浪", "画一道波浪线" -> return GuideMark(InkShape.WAVE)
        "draw a star", "画星星", "画一颗星星" -> return GuideMark(InkShape.STAR)
        "draw a heart", "画爱心", "画一颗爱心" -> return GuideMark(InkShape.HEART)
    }
    for ((shape, form) in targetedMarks) {
        val match = form.matchEntire(request) ?: continue
        val label = markLabel(match.groupValues[1]) ?: return null
        return GuideMark(shape, label)
    }
    return null
}
