package dev.freedive

private val numbered = Regex("""\b([0-9]+)(?:st|nd|rd|th|e|ème|º|ª)\b|第\s*([0-9]+)""", RegexOption.IGNORE_CASE)
private val words = listOf(
    "first|primer[oa]?|premi(?:er|ère)|erste[nr]?", "second|segund[oa]|deuxième|zweite[nr]?",
    "third|tercer[oa]?|troisième|dritte[nr]?", "fourth|cuart[oa]|quatrième|vierte[nr]?",
    "fifth|quint[oa]|cinquième|fünfte[nr]?", "sixth", "seventh", "eighth", "ninth", "tenth"
).mapIndexed { index, alternatives ->
    Regex("""\b(?:$alternatives)\b|第\s*${"一二三四五六七八九十"[index]}(?![一二三四五六七八九十百])""", RegexOption.IGNORE_CASE)
}

private val openItem = Regex(
    """(?:(?:please|now) )?(?:open|select|tap|point to|highlight) (?:the )?(\S+) (?:one|result|entry|item|row)|""" +
        """(?:abre|selecciona) (?:el |la )?(\S+) (?:resultado|elemento)|""" +
        """(?:ouvre|sélectionne) (?:le |la )?(\S+) (?:résultat|élément)|""" +
        """(?:打开|选择|点击|指向)(第[一二三四五六七八九十0-9]+)(?:个(?:结果)?|项|行)""", RegexOption.IGNORE_CASE
)

internal fun String.itemPosition(): Int? {
    val match = openItem.matchEntire(trimEnd('.', '!', '。', '！')) ?: return null
    val number = match.groupValues.drop(1).single { it.isNotEmpty() }
    if (!numbered.matches(number) && words.none { it.matches(number) }) return null
    return number.ordinal()
}

private val playbackItem = Regex(
    """(?:(?:the|el|la|le|das|den|die) )?(\S+)(?: (?:one|item|track|song|result|entry|clip|video|episode|""" +
        """resultado|canción|vídeo|résultat|piste|morceau|titre|lied|titel))?(?: ab)?""", RegexOption.IGNORE_CASE
)
private val playbackIndex = Regex("""(第\s*[一二三四五六七八九十0-9]+)(?:个|首|曲|条)?(?:视频|歌曲|歌|结果|を再生)?""")

// Titles can contain ordinal words. Only a complete position request identifies a row.
internal fun String.playbackPosition(): Int? {
    if (operation() != "play") return null
    val index = ordinal() ?: return null
    if (index == 0) return 0
    val subject = operationSubject() ?: trimEnd('。', '！')
    val number = (playbackIndex.matchEntire(subject) ?: playbackItem.matchEntire(subject))
        ?.groupValues?.get(1) ?: return null
    return index.takeIf { numbered.matches(number) || words.any { it.matches(number) } }
}

private val openDetail = Regex("""\b(?:open|abre|ouvre)\b|打开""", RegexOption.IGNORE_CASE)

// A selected row can remain on the list until the detail view arrives.
internal fun AgentScreen.itemEvidence(request: String, label: String): Boolean {
    if (!openDetail.containsMatchIn(request)) return evidence(label)
    return items.any {
        val target = it.target
        it.label.equals(label, true) && target.label == it.label && !target.editor && !target.selected &&
            !target.actionable && target.listRow == null && target.caption == null
    }
}

// An ordinal refers to Android's collection order. Model row IDs are unrelated.
private fun String.ordinal(): Int? {
    val positions = numbered.findAll(this).map { match ->
        match.groupValues.drop(1).first { it.isNotEmpty() }.toIntOrNull() ?: 0
    }.toMutableSet()
    words.forEachIndexed { index, pattern -> if (pattern.containsMatchIn(this)) positions.add(index + 1) }
    // Zero has no corresponding item. Conflicting references require clarification.
    return if (positions.isEmpty()) null else positions.singleOrNull() ?: 0
}

internal fun AgentScreen.orderedItem(position: Int) = orderedRows()?.getOrNull(position - 1)

// Some apps publish a heading before their collection, without a progress indicator.
internal fun AgentScreen.awaitingRows(position: Int): Boolean {
    if (source.requiresPerson()) return false
    if (source.targets.none { it.listRow != null }) return true
    val visible = orderedRows() ?: return false
    return visible.size < position && (visible.first().listRow?.count ?: 0) >= position
}

internal fun AgentScreen.orderedRows(): List<ControlTarget>? {
    if (source.requiresPerson()) return null
    val rows = source.targets.filter { it.listRow != null }.sortedBy { it.listRow?.index }
    val first = rows.firstOrNull() ?: return null
    val parent = first.node.path.substringBeforeLast('.', "")
    if (parent.isEmpty()) return null
    for ((index, row) in rows.withIndex()) {
        val info = row.listRow ?: return null
        if (info.index != index || info.count != first.listRow?.count || row.node.path.substringBeforeLast('.', "") != parent ||
            !row.available || !row.clickable || row.editor || row.checked != null || row.label.isBlank() ||
            items.none { it.target == row } || source.targets.singleOrNull { it.label.equals(row.label, true) } != row ||
            row.node.navigationRole() || row.right <= row.left || row.bottom <= row.top ||
            index > 0 && rows[index - 1].bottom > row.top) return null
    }
    return rows
}
