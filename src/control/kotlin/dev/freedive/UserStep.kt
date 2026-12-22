package dev.freedive

import dev.freedive.UserStep.Kind

// Literal constraints from the user's words. Observations and model proposals never change them.
internal class UserStep(
    val text: String, val kind: Kind, val position: Int?, order: String = text,
    val navigation: NavigationRequest? = null, val scroll: RequestedScroll? = null,
    val joinedTopic: Boolean = false, val command: ControlStep? = null,
    val tabRequest: String? = null
) {
    enum class Kind { VISIT, OPEN_ITEM, SEARCH, CONTROL, STATE, READ, POINT, NAVIGATE, OTHER }

    val destination = if (kind == Kind.VISIT) text.visitTarget() else null
    val launchLabel = if (kind == Kind.VISIT && destination == null) {
        text.requestedLaunchLabel() ?: text.leadingDestination() ?: englishVisitName(text.lowercase())
    } else null
    val option = if (kind == Kind.STATE) text.requestedOption() else null
    val operation = if (kind == Kind.STATE && option == null) text.operation() else null
    val press = when {
        kind != Kind.CONTROL -> null
        // Keep the quotes so a literal name can never lose its last word.
        command is ControlStep.Tap -> controlLiteral.find(text)?.let { command.copy(label = it.value) } ?: command
        else -> text.requestedPress()
    }
    val pointer = (command as? ControlStep.Point)?.label
    val timed = (operation != null || kind == Kind.CONTROL && text.operation() != null) && text.hasTimingCondition()
    val requestedClip = if (operation == "play") {
        controlLiteral.findAll(text).singleOrNull()?.value?.drop(1)?.dropLast(1)
            ?: if (position == null && !newestRequest.containsMatchIn(text)) text.requestedSubject() else null
    } else null
    val ranked = kind == Kind.SEARCH && newestRequest.containsMatchIn(controlLiteral.replace(order, " "))
    val qualifiers = if (ranked) order.rankedTerms() else emptyList()
    val needsAnswer = kind == Kind.READ && report.containsMatchIn(text)
    val asksForInformation = kind == Kind.READ && (read.containsMatchIn(text) || text.isQuestion()) &&
        !text.removePrefix("tell me ").screenAdviceOnly() && !text.asksForExplanation()
    val aboutList = needsAnswer && resultsObject.containsMatchIn(text)
    val beforeRead = if (kind == Kind.READ) beforeReading(text) else null

    // Check the framing of an embedded request, never its topic or a quoted label.
    val indirect = when (kind) {
        Kind.SEARCH, Kind.OTHER -> {
            val words = controlLiteral.replace(text, " ")
            val start = if (kind == Kind.SEARCH) searchVerb.find(words) else destinationSuffix.find(words)
            start != null && words.take(start.range.first).indirectActionContext()
        }
        else -> false
    }

    // A fragment can be a tab name. One noun cannot prove an unfamiliar operation.
    fun namesSelection(label: String) = when {
        destination != null -> destination.name.equals(label, true)
        kind == Kind.OTHER -> text.equals(label, ignoreCase = true)
        else -> text.supplies(label)
    }

    private fun topic(): String? {
        if (command is ControlStep.Search) return command.text
        val request = text.trimEnd('.', '!', '?', '。', '！', '？')
        val named = searchTopic.find(request)
        val topic = named?.groupValues?.get(2)
            ?: searchVerb.find(request)?.let { request.drop(it.range.last + 1).trim().replaceFirst(surfacePrefix, "") }
            ?: return null
        val scope = if (named?.groups?.get(1) != null) null else destinationSuffix.find(topic)
        val subject = scope?.let { topic.take(it.range.first).trim() } ?: topic
        return controlLiteral.matchEntire(subject)?.value?.drop(1)?.dropLast(1) ?: subject
    }

    val query = if (kind == Kind.SEARCH) topic() else null

    fun keepsTopic(proposed: String) = ranked || query?.sameWords(proposed) != false

    fun requestsVisit(label: String): Boolean {
        if (kind != Kind.VISIT) return false
        destination?.let { return it.app.equals(label, true) }
        if (text.samePlace(label)) return true
        // A mention or a future plan does not request a launch.
        return launchLabel?.samePlace(label) == true
    }
}

internal fun userSteps(request: String, resuming: Boolean, unresolved: Boolean) = buildList<UserStep> {
    val parts = clauses(request).filterNot { interjection.matches(it.text) }
    for ((index, clause) in parts.withIndex()) {
        val part = clause.text
        val words = controlLiteral.replace(part, " ").instructionHead()
        val join = clause.join?.takeIf { lastOrNull()?.kind == Kind.SEARCH &&
            !resultReference.containsMatchIn(words) && !words.requestsChange() && !words.riskyControl() }
        // An embedded question can be the topic, including after a dictated pause.
        val topic = join != null && embeddedQuestion.containsMatchIn(words) &&
            !words.endsWith('?') && !words.substringAfter(' ').isQuestion()
        val navigation = part.requestedNavigation()
        val controls = part.requestedControls()
        val scroll = controls?.requestedScroll()
        val item = words.itemPosition()
        val command = if (navigation == null && scroll == null && item == null) controls?.singleOrNull() else null
        val position = item ?: if (words.operation() == "play") {
            (destinationSuffix.find(words)?.let { words.take(it.range.first) } ?: words).playbackPosition()
        } else null
        val kind = when {
            unresolved -> Kind.OTHER
            index == 0 && parts.size > 1 && part.leadingDestination() != null -> Kind.VISIT
            scroll != null -> Kind.CONTROL
            command is ControlStep.Search || searchCommand.containsMatchIn(words) -> Kind.SEARCH
            command is ControlStep.Tap -> Kind.CONTROL
            command is ControlStep.Point -> Kind.POINT
            words.isQuestion() || words.asksForExplanation() || report.containsMatchIn(words) ||
                !topic && (directQuestion.containsMatchIn(words) || read.containsMatchIn(words)) -> Kind.READ
            point.containsMatchIn(words) -> Kind.POINT
            item != null -> Kind.OPEN_ITEM
            part.visitTarget() != null && part.requestedOption() == null -> Kind.VISIT
            position != null || words.requestsOperation() || part.requestedOption() != null -> Kind.STATE
            navigation != null -> Kind.NAVIGATE
            interaction.containsMatchIn(words) -> Kind.CONTROL
            visitVerb.containsMatchIn(words) -> Kind.VISIT
            searchVerb.containsMatchIn(words) -> Kind.SEARCH
            index == 0 && parts.size > 1 && validAppName(part) &&
                parts.drop(1).any { it.text.requestsOperation() || searchVerb.containsMatchIn(it.text) } -> Kind.VISIT
            // Keep a conjunctive topic intact, but retain unknown work after an explicit sequence.
            join != null -> {
                val prior = removeAt(lastIndex)
                add(UserStep(prior.text + join + part, Kind.SEARCH, null, joinedTopic = true))
                continue
            }
            parts.size > 1 || taskInApp.matches(words) || words.requestsChange() -> Kind.OTHER
            else -> continue
        }
        val tab = if (!resuming && kind == Kind.VISIT && index > 0 && !part.startsWith("open ", true)) {
            val prior = parts[index - 1].text
            val app = prior.requestedLaunchLabel()
            "$prior then $part".takeIf { app != null && it.explicitTab(app) != null }
        } else null
        val step = UserStep(part, kind, position.takeIf { kind == Kind.STATE || item != null },
            navigation = navigation.takeIf { kind == Kind.NAVIGATE }, scroll = scroll.takeIf { kind == Kind.CONTROL },
            command = command, tabRequest = tab)
        step.beforeRead?.let { add(it.movement) }
        // Ordering is a separate requirement even when the user leads with "play".
        if (step.operation == "play" && newestRequest.containsMatchIn(words)) {
            val search = if (lastOrNull()?.kind == Kind.SEARCH) removeAt(lastIndex) else null
            add(UserStep(search?.text ?: part, Kind.SEARCH, null, order = part))
        }
        add(step)
    }
}

// Keep a requested movement separate from the answer that depends on it.
internal class BeforeRead(val request: String, val movement: UserStep)

private fun beforeReading(text: String): BeforeRead? {
    val words = controlLiteral.replace(text) { " ".repeat(it.value.length) }
    val index = words.indexOf(" after ", ignoreCase = true)
    if (index <= 0 || !words.requestsDescription() || words.isQuestion() || words.asksForExplanation() ||
        words.screenAdviceOnly() || words.take(index).indirectActionContext()) return null
    val motion = text.substring(index + " after ".length).trimEnd('.', '?', '!').lowercase()
        .removePrefix("you ").removePrefix("one ").removePrefix("a ")
    val request = if (motion == "scroll") RequestedScroll(ScrollDirection.DOWN)
        else motion.requestedControls()?.requestedScroll() ?: return null
    return BeforeRead(text.take(index), UserStep(motion, Kind.CONTROL, null, scroll = request))
}

private val interjection = Regex("""(?:actually|please|okay|ok|now|I mean|no|instead|请|其实)""", RegexOption.IGNORE_CASE)
private val separator = Regex(
    """\b(?:and then|then|and|after that|next up|to (?=start|play|pause|stop|search|find))\b|[,，]|→|->|然后|接着|之后|并且|再(?!生)""",
    RegexOption.IGNORE_CASE
)
private val read = Regex(
    """\b(?:explain|describe|tell me|read|what|which|why|how|whether|see if|check if)\b|告诉我|解释|什么""",
    RegexOption.IGNORE_CASE
)
private val report = Regex(
    """\b(?:summari[sz]e|sum up|compare|give me a summary|how many|how much|how long|how often)\b|""" +
        """^(?:(?:can|could|would) you )?(?:please )?count\b|总结|概括|比较|多少|多久|几个""", RegexOption.IGNORE_CASE
)
private val resultsObject = Regex("""\b(?:results|matches|list|them)\b|结果|列表""", RegexOption.IGNORE_CASE)
private val resultReference = Regex("""\b(?:it|that|these|them|results)\b""", RegexOption.IGNORE_CASE)
private val point = Regex("""\b(?:point|highlight|where is)\b|指向|在哪""", RegexOption.IGNORE_CASE)
internal val directQuestion = Regex(
    """^(?:please )?(?:what|which|why|how|when|who|explain)\b|^(?:请问)?(?:为什么|什么|如何)""", RegexOption.IGNORE_CASE
)
internal val taskInApp = Regex("""[^ ]+ .+ (?:in|on|using) .+""", RegexOption.IGNORE_CASE)
internal val searchVerb = Regex("""\b(?:search|find|look up|look for|locate|busca|buscas|buscar|recherche|suche)\b|搜索|查找|寻找""", RegexOption.IGNORE_CASE)
private val searchCommand = Regex(
    """^(?:(?:can|could|would) you )?(?:please )?(?:search|find(?! out\b)|look up|look for|locate|busca|buscar|suche|recherche)\b|""" +
        """^(?:请)?(?:搜索|查找|寻找)""", RegexOption.IGNORE_CASE
)
private val embeddedQuestion = Regex("""^(?:what|which|why|how|whether)\b""", RegexOption.IGNORE_CASE)
internal val searchTopic = Regex("""\bsearch(?: ((?!for\b).+?))? for[\s,]+(.+)""", RegexOption.IGNORE_CASE)
private const val currentSurface = """(?:esta pantalla|this screen)"""
private val surfacePrefix = Regex("""^(?:in|on|en) $currentSurface\s+""", RegexOption.IGNORE_CASE)
internal val destinationSuffix = Regex(
    """\b(?:in|inside|within|on|using|en|sur|auf) (?!$currentSurface\b)(.+?)[.!?]?$""", RegexOption.IGNORE_CASE
)
private val article = Regex("""^(?:my|the) +""", RegexOption.IGNORE_CASE)

private val locationStart = Regex("""\b(?:in|into|inside|within|on|using|en|sur|auf)\s+""", RegexOption.IGNORE_CASE)
private val qualifier = Regex("""\b(?:that|which|whose|where)\b""", RegexOption.IGNORE_CASE)
private val statementEnd = Regex("""[.!?\u003B](?=\s)|[。！？；]""")
private val innerDot = Regex("""(?<=[\p{L}\p{N}])\.(?=[\p{L}\p{N}])""")

// A dictated entry can contain verbs of its own. Keep the full text for the model and action checks.
private fun String.instructionHead(): String {
    val split = indexOfAny(charArrayOf(':', '：'))
    if (split < 0 || getOrNull(split + 1)?.isWhitespace() != true) return this
    val head = take(split)
    if (!head.requestsChange() || !locationStart.containsMatchIn(head)) return this
    return if (head.riskyControl() || indirectActionContext()) this else head
}

internal fun String.readingLocation(): String {
    val modifier = qualifier.find(this) ?: return this
    val name = take(modifier.range.first)
    return if (name.isNotBlank() && name.last().isWhitespace()) name.trimEnd() else this
}

internal fun String.launchClause(): String {
    val words = controlLiteral.replace(this, " ").instructionHead()
    return statementEnd.find(words)?.let { words.take(it.range.first) } ?: words
}

// Only a complete destination can justify a launcher intent. No following action inherits it.
internal fun UserStep.namesLocation(label: String, installed: List<String>): Boolean {
    if (kind != Kind.OTHER && kind != Kind.VISIT || indirect || text.requestsTyping(label)) return false
    val words = text.launchClause()
    if (words.riskyControl() || words.isQuestion() || words.asksForExplanation() ||
        searchVerb.containsMatchIn(words) || directQuestion.containsMatchIn(words)) return false
    val location = locationStart.findAll(words).lastOrNull() ?: return false
    val scope = article.replaceFirst(words.substring(location.range.last + 1), "")
    if (!scope.startsWith(label, ignoreCase = true) || !scope.mentions(label)) return false
    if (installed.any { it.length > label.length && scope.startsWith(it, ignoreCase = true) && scope.mentions(it) })
        return false
    val rest = scope.drop(label.length).trimStart().removePrefix("app ").trimStart()
    val framing = if (location.range.first == 0 && visitVerb.matchesAt(rest, 0)) words.dropLast(rest.length) else words
    if (innerDot.replace(framing, " ").indirectActionContext()) return false
    return rest.isEmpty() || rest.first() in ".,:!?。，：！？" || qualifier.matchesAt(rest, 0) ||
        rest.equals("app", true) || visitVerb.matchesAt(rest, 0) || rest.startsWithChange()
}

private fun String.sameWords(other: String) =
    filterNot(Char::isWhitespace).equals(other.filterNot(Char::isWhitespace), true)

internal fun String.samePlace(name: String): Boolean {
    val requested = trim()
    val label = name.filterNot(Char::isWhitespace)
    return label.isNotEmpty() && (requested.filterNot(Char::isWhitespace).equals(label, true) ||
        article.replaceFirst(requested, "").filterNot(Char::isWhitespace).equals(label, true))
}
private val unfinishedSearch = Regex(
    """(?:\b(?:search|search .+ for|find|look up|look for|locate)(?: (?:for|me|the|latest|newest))*|搜索|查找|寻找)$""",
    RegexOption.IGNORE_CASE
)
internal val newestRequest = Regex("""\b(?:newest|latest|most recent)\b|最新""", RegexOption.IGNORE_CASE)
private val owner = Regex("""([\p{L}\p{M}\p{N}_-]+)['’]s (?:newest|latest|most recent)\b""", RegexOption.IGNORE_CASE)
private val rankedSubject = Regex(
    """\b(?:newest|latest|most recent) (.+?) (?:videos?|clips?|articles?|episodes?|posts?|tracks?|recordings?)\b""",
    RegexOption.IGNORE_CASE
)
private val about = Regex("""\babout (.+?)[.!?]?$""", RegexOption.IGNORE_CASE)

// A narrower query cannot remove a named owner or topic from the result check.
private fun String.rankedTerms() = listOfNotNull(
    owner.find(this)?.groupValues?.get(1), rankedSubject.find(this)?.groupValues?.get(1),
    about.find(this)?.groupValues?.get(1)
).map { it.trim('"', '“', '”') }.distinct()
private val interaction = Regex("""\b(?:tap|click|hold|press|drag|swipe|scroll|move|type)\b|点击|点按|轻点|长按|滑动""", RegexOption.IGNORE_CASE)
internal val visitVerb = Regex("""\b(?:open|launch|show|display|view|go to|switch to|select|bring up|pull up)\b|打开|进入|选择""", RegexOption.IGNORE_CASE)
private data class GoalClause(val text: String, val join: String? = null)
private val topicJoin = Regex("""[,，](?:\s*and)?|and""", RegexOption.IGNORE_CASE)
private val holdJoin = Regex("""(?<=\bpress )and(?= hold\b)""", RegexOption.IGNORE_CASE)

private fun clauses(goal: String): List<GoalClause> {
    val text = controlLiteral.replace(goal) { " ".repeat(it.value.length) }
    if (text.contains(" and ", true) && text.contains("add ", true) && destinationSuffix.find(text)?.let {
            text.take(it.range.first).keypadInput() != null && !separator.containsMatchIn(it.groupValues[1])
        } == true) return listOf(GoalClause(goal))
    val parts = mutableListOf<GoalClause>()
    var start = 0
    var previousEnd = 0
    fun append(end: Int) {
        val part = goal.substring(start, end).trim()
        if (part.isEmpty()) return
        val begin = goal.indexOf(part, start)
        val join = goal.substring(previousEnd, begin).takeIf { topicJoin.matches(it.trim()) }
        parts += GoalClause(part, join)
        previousEnd = begin + part.length
    }
    for (match in separator.findAll(text)) {
        if (match.value.equals("and", true) && holdJoin.matchesAt(text, match.range.first)) continue
        // "Point to Play" names a control. "Open Atlas to play" has a second action.
        if (match.value.startsWith("to ", true)) {
            val before = text.substring(start, match.range.first)
            if (before.indirectActionContext() || point.containsMatchIn(before) || before.mentions("scroll") ||
                before.trimEnd().substringAfterLast(' ').equals("how", true)) continue
        }
        // Preserve a dictated pause before the topic, including a quoted title.
        if ((match.value == "," || match.value == "，") &&
            unfinishedSearch.containsMatchIn(text.substring(start, match.range.first).trim())) continue
        append(match.range.first)
        start = match.range.last + 1
    }
    append(goal.length)
    return parts
}

internal fun String.needsMoreThanSelection() = clauses(this).any { (text) ->
    text.requestsOperation() || searchVerb.containsMatchIn(text) || read.containsMatchIn(text) ||
        report.containsMatchIn(text) || point.containsMatchIn(text)
}
