package dev.freedive

private val newestFirst = Regex("""(?:sorted by )?(?:(?:newest|latest|most recent) first|newest|latest|most recent)|最新""",
    RegexOption.IGNORE_CASE)
private val published = Regex("""published ([1-9][0-9]{0,2}) (minute|hour|day|week)s? ago""", RegexOption.IGNORE_CASE)
private val publishedZh = Regex("""发布于\s*([1-9][0-9]{0,2})\s*(分钟|小时|天|周)前""")
private val fileName = Regex("""([^/\\]+)\.[A-Za-z][A-Za-z0-9]{0,11}""")
private val readableDocument = Regex(
    """[\p{L}\p{N}][\p{L}\p{M}\p{N} _()'’-]*\.(?:txt|md|pdf|rtf|csv|od[stp]|docx?|xlsx?|pptx?|epub)""",
    RegexOption.IGNORE_CASE
)
private val documentName = Regex(
    """(?:(?:please|can you|could you|would you) )*(?:find|locate|look for|search(?: [\p{L}\p{N}._'-]+)? for)[\s,]+""" +
        """(?:(?:my|the|a|an) )?(?:(?:file|document) (?:named|called) )?(.+?)(?: (?:in|from|under|inside|within|on) .+)?[.!?]?|""" +
        """请?(?:在[^，,]*)?(?:搜索|查找|寻找)(?:我的)?(.+?)[。？！]?""", RegexOption.IGNORE_CASE
)

internal fun String.isDocumentName() = readableDocument.matches(this)

internal fun String.requestedTitle(label: String): String? {
    if (supplies(label)) return label
    val stem = fileName.matchEntire(label)?.groupValues?.get(1) ?: return null
    if (stem.isBlank() || !supplies(stem)) return null
    val otherExtension = Regex(Regex.escape(stem) + """\.[A-Za-z0-9]+""", RegexOption.IGNORE_CASE)
    return stem.takeUnless { otherExtension.containsMatchIn(this) }
}

internal fun AgentScreen.requestedDocument(request: String, title: String): ControlTarget? {
    if (source.requiresPerson() || !title.isDocumentName() || controlLabel(title) != title ||
        !title.safeActionLabel()) return null
    val name = request.requestedTitle(title) ?: return null
    val phrase = controlLiteral.replace(request) { it.value.drop(1).dropLast(1) }
    val spoken = documentName.matchEntire(phrase)?.groupValues?.drop(1)?.singleOrNull { it.isNotBlank() } ?: return null
    if (!spoken.equals(name, true)) return null
    val target = source.targets.singleOrNull {
        fileName.matches(it.label) && request.requestedTitle(it.label).equals(name, true)
    } ?: return null
    return target.takeIf {
        it.label == title && it.available && !it.editor && it.checked == null &&
            items.singleOrNull { row -> row.target == it }?.label == title
    }
}

private val operation = Regex(
    """\b(?:start|play|reproduce|reproducir|joue|jouer|spiel|spiele|abspielen|pause|pausa|pausar|resume|stop)\b|""" +
        """开始|播放|暂停|继续播放|停止|再生|一時停止""", RegexOption.IGNORE_CASE
)
private val operationLead = Regex(
    """请|(?:(?:actually|now|I mean) )?(?:(?:can|could|would) you )?(?:please )?""", RegexOption.IGNORE_CASE
)

internal fun String.requestsOperation(): Boolean {
    val start = operationLead.matchAt(this, 0)?.value?.length ?: 0
    return operation.matchAt(this, start) != null
}

internal fun String.operation() = when (val command = operation.find(this)?.value?.lowercase()) {
    "reproduce", "reproducir", "joue", "jouer", "spiel", "spiele", "abspielen", "播放", "再生" -> "play"
    "暂停", "一時停止", "pausa", "pausar" -> "pause"
    "继续播放" -> "resume"
    "开始" -> "start"
    "停止" -> "stop"
    else -> command
}

// A playable title can contain a verb without being a player control.
internal fun ControlTarget.operation() = if (mediaDescription == null) label.operation() else null

internal fun ControlTarget.playButton() = operation.matches(label) && operation() == "play"

internal fun String.operationSubject(): String? {
    val command = operation.find(this) ?: return null
    val subject = substring(command.range.last + 1).trim().trimEnd('.', '!', '?', '。', '！', '？')
    return controlLiteral.matchEntire(subject)?.value?.drop(1)?.dropLast(1) ?: subject.takeIf { it.isNotBlank() }
}

private val currentMedia = Regex(
    """it|this|that|(?:this |that |the |the current |the selected )?(?:one|track|song|clip|video|episode|music|recording)|""" +
        """它|这个|那个|当前(?:歌曲|视频)|これ|それ""", RegexOption.IGNORE_CASE
)

internal fun String.requestedSubject() = operationSubject()?.takeUnless(currentMedia::matches)

internal fun AgentScreen.matchingResults(
    query: String, ranked: Boolean, qualifiers: List<String> = emptyList()
): List<ControlTarget> {
    if (source.requiresPerson() || emptyResults()) return emptyList()
    val matches = allRows.filter { row ->
        !row.target.editor && !row.target.isSearchControl() && !row.label.equals(app, true) &&
            !row.target.node.navigationRole() && (!ranked || !newestFirst.matches(row.label)) && row.label.supplies(query) &&
            row.target.node.className != "android.webkit.WebView" && qualifiers.all { term ->
                row.label.supplies(term) || row.target.listRow != null && allRows.any { detail ->
                    !detail.target.actionable && !detail.target.editor &&
                        detail.target.node.path.substringBeforeLast('.', "") == row.target.node.path &&
                        detail.label.supplies(term)
                }
            }
    }.map { it.target }
    if (!ranked) return matches
    if (source.targets.any { ScrollDirection.UP in it.scrollActions }) return emptyList()
    val first = matches.minOfOrNull { it.top } ?: return emptyList()
    // Android can omit a scroll action while an earlier native row is clipped.
    val rows = if (matches.any { it.listRow != null }) {
        orderedRows()?.takeIf { it.containsAll(matches) } ?: return emptyList()
    } else null
    val ordered = items.any {
        it.target.top <= first && newestFirst.matches(it.label) && (it.target.selected ||
            !it.target.actionable && !it.target.editor && (it.label.mentions("first") || it.label.mentions("sorted by")))
    }
    val newest = rows?.let { newestPublished(matches, it) }
    if (!ordered) return listOfNotNull(newest)
    val top = matches.singleOrNull { it.top == first } ?: return emptyList()
    if (newest != null && newest != top || matches.count { it.label.equals(top.label, true) } != 1) return emptyList()
    return listOf(top)
}

// Compare only like-for-like ages attached to every row of a complete native list.
private fun AgentScreen.newestPublished(matches: List<ControlTarget>, rows: List<ControlTarget>): ControlTarget? {
    if (rows.size != rows.first().listRow?.count || source.targets.any { ScrollDirection.DOWN in it.scrollActions })
        return null
    var unit: String? = null
    val ages = rows.associateWith { row ->
        val child = source.targets.singleOrNull {
            it.node.path.substringBeforeLast('.', "") == row.node.path
        } ?: return null
        if (child.actionable || child.editor || items.none { it.target == child }) return null
        val age = published.matchEntire(child.label) ?: publishedZh.matchEntire(child.label) ?: return null
        val units = age.groupValues[2].lowercase()
        if (unit != null && unit != units) return null
        unit = units
        age.groupValues[1].toInt()
    }
    val minimum = matches.minOfOrNull(ages::getValue) ?: return null
    return matches.singleOrNull { ages[it] == minimum }
}

internal fun AgentScreen.playbackStarted(before: AgentScreen, title: String): ControlTarget? {
    if (!before.source.canRefresh(source) || !evidence(title)) return null
    fun AgentScreen.pause() = items.filter {
        it.target.mediaDescription == null && it.target.clickable && !it.target.editor && it.target.checked == null &&
            (it.label.equals("pause playback", true) || operation.matches(it.label) && it.label.operation() == "pause")
    }
    if (before.pause().isNotEmpty()) return null
    return pause().singleOrNull()?.target
}

// Inserting a sibling can move or rebuild the approved button.
private fun ControlScreen.replacement(before: ControlScreen, target: ControlTarget): ControlTarget? {
    targets.singleOrNull { it.node == target.node }?.let { return it }
    val id = target.node.viewId?.takeIf { it.isNotBlank() } ?: return null
    if (target.node.className.isNullOrBlank() || before.targets.singleOrNull { it.node.viewId == id } != target)
        return null
    val next = targets.singleOrNull { it.node.viewId == id } ?: return null
    fun ControlTarget.coversCenter(other: ControlTarget) = contains(
        (other.left + other.right) / 2, (other.top + other.bottom) / 2
    )
    return next.takeIf {
        it.node.className == target.node.className && it.node.uniqueId == target.node.uniqueId &&
            it.coversCenter(target) && target.coversCenter(it)
    }
}

// An inverse action must replace the very control the user approved.
internal fun AgentScreen.controlTransition(before: AgentScreen, target: ControlTarget): ControlTarget? {
    if (!before.source.canRefresh(source) || !target.available || !target.clickable || target.editor ||
        target.mediaDescription != null || target.checked != null || target.label.riskyControl() ||
        before.allRows.singleOrNull { it.label.equals(target.label, true) }?.target != target ||
        before.source.targets.singleOrNull { it.node == target.node } != target) return null
    val command = operation.matchAt(target.label, 0)?.value ?: return null
    val inverse = when (command.operation()) {
        "start", "play", "resume" -> setOf("pause", "stop")
        "pause" -> setOf("resume", "play", "start")
        "stop" -> setOf("start", "play")
        else -> return null
    }
    val next = source.replacement(before.source, target) ?: return null
    fun AgentScreen.selection(exclude: ControlTarget) = items.filter {
        it.target.selected && it.target != exclude
    }.map { it.label }
    val replacement = operation.matchAt(next.label, 0)?.value ?: return null
    if (replacement.operation() !in inverse || selection(next) != before.selection(target) ||
        before.source.targets.any { it.clickable && it.label.equals(next.label, true) } ||
        source.targets.any { it.clickable && it.label.equals(target.label, true) } ||
        !target.label.drop(command.length).equals(next.label.drop(replacement.length), true)) return null
    return next.takeIf {
        it.mediaDescription == null && it.available && it.clickable && !it.editor &&
            it.checked == null && it.caption == target.caption &&
            !it.label.riskyControl() && allRows.singleOrNull { row -> row.label.equals(it.label, true) }?.target == it
    }
}
