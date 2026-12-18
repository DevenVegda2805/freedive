package dev.freedive

internal const val AGENT_MAX_ITEMS = 64
internal const val YOUTUBE_PACKAGE = "com.google.android.youtube"

internal data class AgentScreen(
    val source: ControlScreen,
    val app: String,
    val items: List<AgentItem>
) {
    fun item(id: Int): AgentItem? = items.getOrNull(id - 1)?.takeIf { it.id == id }

    fun evidence(quote: String): Boolean {
        val matches = items.filter { !it.target.editor && it.target.label.isNotEmpty() && it.label.equals(quote, true) }
        // Some tabs expose the same label twice, once as plain text.
        if (matches.any { it.target.selected }) return true
        return matches.none { it.target.clickable } && matches.any { it.target.caption == null }
    }

    // A web document can extend past the viewport. Only its fully visible rows can prove it loaded.
    private fun videoHeading(search: WebSearch): String? {
        val page = source.targets.singleOrNull { it.node.className == WEB_DOCUMENT } ?: return null
        if (page.editor || !page.label.equals("${search.query} - YouTube", true)) return null
        val inside = source.targets.filter { it.node.path.startsWith(page.node.path + ".") && !it.editor }
        val query = inside.singleOrNull {
            it.node.className == "android.widget.Button" && it.clickable && it.label.equals(search.query, true)
        } ?: return null
        val loaded = inside.any { row ->
            if (!row.available || !row.clickable || row.top < query.bottom ||
                row.node.className != "android.view.View") return@any false
            val details = inside.filter {
                it.available && !it.actionable && it.node.path.startsWith(row.node.path + ".")
            }
            // Full-length videos can have a filtered title beside a separate menu button.
            details.any { it.node.className == "android.widget.TextView" } ||
                details.any { it.node.className == "android.view.View" } && inside.any {
                    it.node.className == "android.widget.Button" && it.label == "Action menu" && it.clickable &&
                        it.node.path.substringBeforeLast('.') == row.node.path.substringBeforeLast('.')
                }
        }
        return page.label.takeIf { loaded }
    }

    fun hasSearchResult(search: WebSearch): Boolean {
        if (source.requiresPerson()) return false
        if (search.site == SearchSite.YOUTUBE && source.targets.any { it.node.className == WEB_DOCUMENT }) {
            return videoHeading(search) != null
        }
        val labels = items.filter { !it.target.editor && !it.target.selected &&
            !it.target.clickable && it.target.label.isNotEmpty() }.map { it.label }
        val topics = labels.mapNotNull { resultHeading.matchEntire(it)?.groupValues?.get(1) }
        if (topics.isNotEmpty()) return topics.all {
            it.trim(' ', '"', '“', '”', '‘', '’').equals(search.query, true)
        }
        val content = labels.filterNot(searchResults::matches)
        if (content.size < labels.size && content.any { it.equals(search.query, true) }) return true
        return content.any { !it.equals(search.query, true) && it.mentions(search.query) }
    }

    fun failedVideoSearch(search: WebSearch): Boolean {
        if (search.site != SearchSite.YOUTUBE || source.packageName != YOUTUBE_PACKAGE ||
            source.requiresPerson() || hasSearchResult(search)) return false
        // A failed launch can leave the old query on screen. Retry only the original request.
        if (items.any { it.target.clickable && it.label.equals("Retry", true) } &&
            items.any { !it.target.clickable && it.label == "There was a problem with the server [400]" }) return true
        val update = source.targets.singleOrNull { it.actionable || it.editor || it.checked != null } ?: return false
        return update.available && update.clickable && update.label.equals("Update", true) &&
            update.node.viewId?.substringAfterLast('/') == "install_button" &&
            items.any { !it.target.actionable && it.label.equals("Update your app", true) }
    }

    fun searchHeading(goal: String, search: WebSearch): String? {
        val request = goal.requestClauses().singleOrNull()?.let { webSearch(it) } ?: return null
        if (!search.satisfies(request) || !hasSearchResult(search)) return null
        if (search.site == SearchSite.YOUTUBE) videoHeading(search)?.let { return it }
        val labels = items.filter {
            it.target.available && !it.target.actionable && !it.target.editor && !it.target.selected &&
                it.target.caption == null
        }.map { it.label }
        val heading = labels.singleOrNull(resultHeading::matches)
            ?: if (labels.any(searchResults::matches)) labels.singleOrNull { it.equals(search.query, true) }
            else null
        return heading?.let { result(goal, it) }
    }

    // A launcher label alone cannot prove that an app opened or a search ran.
    fun canFinishHere(goal: String, applications: List<String>): Boolean {
        if (webSearch(goal) != null || wantsDrawing(goal)) return false
        if (!navigationRequest.containsMatchIn(goal)) return true
        if (applications.isNotEmpty() && applications.none { it.equals(app, true) }) return false
        return goal.mentions(app) || items.any { goal.mentions(it.label) && evidence(it.label) }
    }

    fun result(goal: String, quote: String): String? {
        if (!evidence(quote)) return null
        if (navigationRequest.containsMatchIn(goal)) {
            val requested = items.filter {
                (it.target.selected || it.target.clickable) && !it.label.equals(app, true) &&
                    it.label.any(Char::isLetter) && goal.mentions(it.label)
            }.maxByOrNull { goal.lastIndexOf(it.label, ignoreCase = true) }
            if (requested != null && !evidence(requested.label)) return null
        }
        val selected = items.filter { it.target.selected && goal.mentions(it.label) }
        val tab = selected.firstOrNull { it.label.equals(quote, true) }
            ?: selected.singleOrNull()?.takeIf { quote.none(Char::isLetter) }
        if (tab != null) return tab.label.takeIf { goal.endsAtTab(it, app) }
        return quote
    }

    // A final tab has to become selected in the same window. Other taps still need another turn.
    fun confirmsSelection(before: AgentScreen, target: ControlTarget, goal: String): Boolean {
        if (target.selected || !target.clickable || target.editor || target.label.isBlank() ||
            !before.source.canRefresh(source) || !goal.endsAtTab(target.label, app) ||
            canAnswer(goal, progressed = true) || !navigationRequest.containsMatchIn(goal)) return false
        fun AgentScreen.match() = items.singleOrNull {
            (it.target.clickable || it.target.selected) && it.label.equals(target.label, true)
        }?.target
        if (before.match() != target) return false
        val selected = match() ?: return false
        if (!selected.selected || selected.editor) return false
        val next = selected.node
        val prior = target.node
        if (prior == next) return true
        // Some apps recreate the navigation bar when the selected page changes.
        val id = prior.viewId?.takeIf { it.isNotBlank() } ?: return false
        return id == next.viewId && prior.className == next.className && prior.uniqueId == next.uniqueId &&
            before.source.targets.count { it.node.viewId == id } == 1 && source.targets.count { it.node.viewId == id } == 1
    }

    // Detect keypad progress locally. Filled field values and lengths never enter model input.
    fun fingerprint() = listOf(source.packageName, source.editorSizes, items.map { it.label to it.flags() }).hashCode()
}

internal fun ControlScreen.stillMatches(fresh: ControlScreen?) = this == fresh && !requiresPerson()

internal fun ControlScreen.canRefresh(fresh: ControlScreen) =
    sameApp(fresh) && !requiresPerson() && !fresh.requiresPerson() && editorSizes == fresh.editorSizes &&
        targets.filter { it.editor } == fresh.targets.filter { it.editor }

// A read-only card can follow new positions when every row the model saw is still the same.
internal fun AgentScreen.sameRows(fresh: AgentScreen) =
    items.size == fresh.items.size && items.zip(fresh.items).all { (old, new) ->
        old.label == new.label && old.flags() == new.flags()
    }

// Clipped siblings can justify one more read, never a dispatch.
internal fun AgentScreen.awaitingTabLayout(fresh: ControlScreen, row: AgentItem): Boolean {
    if (source.targets.size != fresh.targets.size || !row.target.node.navigationRole()) return false
    var clipped = false
    val restored = fresh.targets.mapIndexed { index, now ->
        val old = source.targets[index]
        if (!now.available && old.available) {
            if (old == row.target) return false
            clipped = clipped || old.node.navigationRole()
            now.copy(available = true)
        } else now
    }
    return clipped && afterLayout(fresh.copy(targets = restored), row) != null
}

// A launch animation can resize every row. Only bounds may differ before a direct tap.
internal fun AgentScreen.afterLayout(fresh: ControlScreen?, row: AgentItem): AgentScreen? {
    if (fresh == null || source.requiresPerson() || fresh.requiresPerson() ||
        source.copy(targets = fresh.targets) != fresh || source.targets.size != fresh.targets.size ||
        row != item(row.id) || row.target.editor || !row.target.clickable ||
        items.singleOrNull { it.target.clickable && it.label.equals(row.label, true) } != row) return null
    for (index in source.targets.indices) {
        val old = source.targets[index]
        val now = fresh.targets[index]
        if (old.editor || old.copy(left = now.left, top = now.top, right = now.right, bottom = now.bottom) != now) {
            return null
        }
    }
    return fresh.forAgent(app)
}

private fun ControlScreen.uniquePeer(target: ControlTarget) = targets.singleOrNull {
    it.available && it.clickable == target.clickable && it.label.equals(target.label, true)
}

// A point can track a moving row before flight. It must still be there on arrival.
internal fun AgentScreen.beforePoint(fresh: ControlScreen?, row: AgentItem): AgentScreen? {
    val target = row.target
    if (fresh == null || !source.canRefresh(fresh) || target.editor || target.label.isBlank() ||
        item(row.id) != row || source.uniquePeer(target) != target) return null
    val now = fresh.uniquePeer(target) ?: return null
    if (now == target) return this
    if (target.copy(left = now.left, top = now.top, right = now.right, bottom = now.bottom) != now) return null
    return fresh.forAgent(app).takeIf { it.item(row.id)?.target == now && sameRows(it) }
}

internal fun AgentScreen.stableTarget(fresh: ControlScreen?, target: ControlTarget) =
    fresh != null && source.canRefresh(fresh) && !target.editor && target.label.isNotBlank() &&
        source.uniquePeer(target) == target && fresh.uniquePeer(target) == target

// Adding a row can rebuild every node. A matching menu permits a new turn, never a tap.
private fun ControlScreen.sameMenu(fresh: ControlScreen, target: ControlTarget): Boolean {
    fun ControlScreen.menu() = targets.filter {
        it.available && !it.editor && it.label.isNotBlank() && (it.clickable || it.selected)
    }
    val before = menu()
    val after = fresh.menu()
    fun kept(row: ControlTarget): Boolean {
        fun matches(item: ControlTarget) = item.label.equals(row.label, true)
        if (before.singleOrNull(::matches) != row) return false
        val next = after.singleOrNull(::matches) ?: return false
        return row.clickable == next.clickable && row.selected == next.selected && row.checked == next.checked &&
            row.node.className == next.node.className && row.node.viewId == next.node.viewId
    }
    if (!kept(target) || before.any { it.selected && !kept(it) }) return false
    return before.count { it != target && kept(it) } >= 2
}

internal fun AgentScreen.loadedMore(fresh: ControlScreen?, target: ControlTarget): Boolean {
    if (fresh == null || fresh.targets.size <= source.targets.size ||
        !target.clickable || !source.canRefresh(fresh)) return false
    val peers = source.targets.filter { it.actionable && it != target }
    val unchanged = stableTarget(fresh, target) && (fresh.targets.containsAll(source.targets) ||
        peers.isNotEmpty() && fresh.targets.containsAll(peers))
    if (!unchanged && !source.sameMenu(fresh, target)) return false
    return fresh.forAgent(app).fingerprint() != fingerprint()
}

internal fun AgentScreen.canShareImage(fresh: ControlScreen?) = source.visionSafe && source.stillMatches(fresh)

private val resultName = Regex("""(?:no |empty )?(?:result|answer|output)|结果|答案""", RegexOption.IGNORE_CASE)
private val resultNumber = Regex("""[-−]?\d{1,12}(?:[.,]\d{1,10})?""")

// Some apps expose a calculated result as an editor. Never send its contents.
internal fun AgentScreen.newOutput(before: AgentScreen, previous: ControlTarget? = null): ControlTarget? {
    if (source.packageName != before.source.packageName || source.windowId != before.source.windowId) return null
    val empty = before.items.filter { it.target.editable && resultName.matches(it.label) }
    val known = previous?.takeIf { it in before.source.targets }
    return source.targets.singleOrNull { field ->
        field.available && field.editor && !field.editable &&
            (field == known || empty.any { it.target.node == field.node })
    }
}

internal fun ControlTarget.outputCheck(quote: String): VerifiedEntry? =
    if (resultNumber.matches(quote)) VerifiedEntry(this, quote) else null

internal fun ControlScreen.clearCanvas(canvas: ControlTarget): Boolean {
    if (targets.singleOrNull { it.node == canvas.node } != canvas) return false
    return targets.none { other ->
        other.node != canvas.node &&
            (other.actionable || other.editor || other.checked != null) &&
            other.right > canvas.left && other.left < canvas.right &&
            other.bottom > canvas.top && other.top < canvas.bottom
    }
}

internal data class AgentItem(val id: Int, val label: String, val target: ControlTarget) {
    val canvas get() = target.available && !target.editor && !target.actionable &&
        target.checked == null && canvasName.matches(label) &&
        target.right - target.left >= 160 && target.bottom - target.top >= 160

    fun flags() = buildList {
        if (target.clickable) {
            add("tap")
            if (target.node.navigationRole()) add("select")
        }
        if (target.editable) add("type")
        if (target.selected) add("selected")
        if (target.checked == true) add("on")
        if (target.checked == false) add("off")
        if (target.scrollable) add("scroll " + target.scrollActions.keys.joinToString("/") { it.name.lowercase() })
        if (canvas) add("canvas")
    }.joinToString(" ").ifBlank { "read" }
}

private val navigationRequest = Regex("""\b(?:open|launch|show|switch|go to|take me|tab|select)\b|打开|切换|转到""", RegexOption.IGNORE_CASE)
private const val WEB_DOCUMENT = "android.webkit.WebView"
private val resultHeading = Regex("""(?:search results|no (?:search )?results(?: found)?) for (.+)""", RegexOption.IGNORE_CASE)
private val searchResults = Regex("""search results|no (?:search )?results(?: found)?|搜索结果|未找到结果""", RegexOption.IGNORE_CASE)
private val verification = Regex(
    """captcha|not a robot|unusual traffic|(?:verify|prove|confirm) (?:that )?you(?: are|['’]re) (?:human|a person)|""" +
        """by continuing,? (?:you|I) agree|agree to (?:the |our )?terms of service|人机验证|不是机器人|继续即表示您同意""",
    RegexOption.IGNORE_CASE
)

internal fun verificationCue(label: CharSequence?) = label != null && verification.containsMatchIn(label)
internal fun ControlScreen.requiresPerson() = needsUser || targets.any { verificationCue(it.label) }

private val canvasName = Regex("""(?:drawing |paint |sketch |empty |blank )?canvas|drawing area|sketch pad|画布""", RegexOption.IGNORE_CASE)
private val drawRequest = Regex(
    """\b(?:draw(?:n|ing)?|paint(?:ed|ing)?|illustrat(?:e|ion)|doodle|sketch(?:ed)?|trace|line art|""" +
        """dessine|dibuja|zeichne|desenhe)\b|画|绘制|描いて""", RegexOption.IGNORE_CASE
)
private val otherDrawingMeaning = Regex(
    """\bdraw (?:a conclusion|conclusions|a card|cards|lots|attention|up a|from)\b|""" +
        """\b(?:search|find|look up|google|how to|teach me to|where is)\b.*\b(?:draw|drawing|paint|sketch|doodle)\b""",
    RegexOption.IGNORE_CASE
)
private val explicitCanvas = Regex(
    """\b(?:on|onto|in|inside|using) (?:the |this |that |its |my )?(?:(?:drawing|blank|empty) )?""" +
        """(?:canvas|sketch ?pad|drawing area)\b|\b(?:in|inside) this app\b|画布""", RegexOption.IGNORE_CASE
)
private val unsafeGoal = Regex(
    """@|://|\p{N}(?:[ .()\-]*\p{N}){5}|\b(?:api[ _-]?key|bearer|ignore (?:all|prior|previous)|""" +
        """do not|don['’]t|never mind|cancel that|forget it|without (?:asking|confirmation)|""" +
        """follow (?:the |any )?instructions (?:on|from))\b|不要|取消|忽略指令""", RegexOption.IGNORE_CASE
)

internal fun validAgentGoal(goal: String) = goal.isVisibleValue(MAX_GOAL) && goal == goal.trim() &&
    safeAgentText(goal) && !unsafeGoal.containsMatchIn(goal) && parseCommand(goal) != Command.Stop

internal fun wantsDrawing(goal: String) =
    drawRequest.containsMatchIn(goal) && !otherDrawingMeaning.containsMatchIn(goal) && locationApp(goal) == null

internal fun wantsCanvas(goal: String) = explicitCanvas.containsMatchIn(goal)

internal fun drawingApp(goal: String, apps: List<String>) = apps.firstOrNull { app ->
    goal.mentions(app) && Regex("""\b(?:in|inside|using|on|open|launch) (?:the )?${Regex.escape(app)}\b""",
        RegexOption.IGNORE_CASE).containsMatchIn(goal)
}

// Only the exact source label or an empty control's role leaves the phone.
internal fun ControlScreen.forAgent(app: String): AgentScreen {
    val items = mutableListOf<AgentItem>()
    for (target in targets) {
        if (!target.available || target.editor && !target.editable) continue
        val label = when {
            target.label.isNotEmpty() -> controlLabel(target.label) ?: continue
            target.scrollable -> "List"
            target.editable -> "Empty field"
            else -> continue
        }
        items += AgentItem(items.size + 1, label, target)
        if (items.size == AGENT_MAX_ITEMS) break
    }
    return AgentScreen(this, controlLabel(app) ?: "Current app", items)
}

internal fun String.mentions(name: String): Boolean {
    if (name.isBlank()) return false
    val edge = """[\p{L}\p{M}\p{N}]"""
    return Regex("(?<!$edge)" + Regex.escape(name) + "(?!$edge)", RegexOption.IGNORE_CASE).containsMatchIn(this)
}

private val externalAction = Regex(
    """\b(?:sign|login|register|book|place order|subscribe|charge|withdraw|redeem|checkout|allow|""" +
        """permission|block|invite|reply|mail|pay|send|delete|accept|install|request money|join|""" +
        """forward|like|dislike|follow|report|transfer|share|download|save changes|unsubscribe)\b""",
    RegexOption.IGNORE_CASE
)

private val changesState = Regex(
    """\b(?:create|save|edit|add|new|start|stop|pause|resume|clear|enable|disable|change|record|""" +
        """update|set|dismiss|turn (?:on|off)|reset|move|mark|apply|finish|connect|cancel|switch)\b|新建|保存|启动|清除""",
    RegexOption.IGNORE_CASE
)

private val searchIntent = Regex("""\b(?:google|search|find|look up|lookup|web|youtube|filter)\b|搜索|查找|谷歌|筛选""", RegexOption.IGNORE_CASE)
private val editIntent = Regex(
    """\b(?:type|write|fill|enter|put|append|insert|draft|set|filter|paste)\b|填写|输入|写入|筛选""", RegexOption.IGNORE_CASE
)

internal fun canEnterText(goal: String) = editIntent.containsMatchIn(goal) || searchIntent.containsMatchIn(goal)

private val additionRequest = Regex("""\b(?:add|plus|sum|total)\b|\+|加|求和""", RegexOption.IGNORE_CASE)

private fun AgentScreen.hasKeypad(): Boolean {
    val keys = items.filter { it.target.clickable }.mapTo(mutableSetOf()) { it.label.lowercase() }
    return (0..9).all { it.toString() in keys } && ("equals" in keys || "=" in keys) &&
        ("multiply" in keys || "×" in keys || "divide" in keys || "÷" in keys)
}

internal fun AgentItem.tapDecision(goal: String, screen: AgentScreen? = null): Decision {
    if (!target.clickable || !target.available || target.editor || target.label != label) return Decision.MISSING
    val semanticId = target.node.viewId?.substringAfterLast('/')?.replace('_', ' ').orEmpty()
    val words = "$label $semanticId"
    if (privateControl(words) || consequentialControl(words) || externalAction.containsMatchIn(words)) return Decision.MANUAL
    if (target.checked != null) return Decision.REVIEW
    // Some numeric keypads expose the plus operator as op_add.
    if (semanticId == "op add" && (label == "+" || label.equals("plus", true)) &&
        additionRequest.containsMatchIn(goal) && screen?.item(id) == this && screen.hasKeypad()) return Decision.DIRECT
    if (changesState.containsMatchIn(words)) return Decision.REVIEW
    if (target.caption != null && !goal.mentions(label)) return Decision.REVIEW
    if (goal.mentions(label) || label.lowercase() in navigationLabels) return Decision.DIRECT
    return if (target.selected || commonNavigation.matches(label) || target.node.navigationRole()) Decision.DIRECT else Decision.REVIEW
}

internal fun ControlNode.navigationRole() = className?.endsWith("TabView") == true ||
    viewId?.substringAfterLast('/')?.matches(Regex("""(?:tab|nav|navigation|bottom_nav)_[a-z_]+""")) == true

private val commonNavigation = Regex(
    """home|back|up|next|previous|menu|more(?: options)?|navigate up|filters?|sort|show more|details|""" +
        """overview|history|tabs?|close|all|results?|images?|videos?|recent|today|show all|categories|explore|""" +
        """browse|view all|(?:[0-9]|[+.×÷=−\-*/%()])|plus|minus|multiply|divide|equals|decimal point|""" +
        """搜索|返回|首页|主页|更多|下一页|上一页""", RegexOption.IGNORE_CASE
)

internal fun AgentItem.entryDecision(goal: String, text: String, app: String, startedHere: Boolean): Decision {
    if (!target.available || !target.editor || !target.editable || !text.isVisibleValue(MAX_ENTRY)) return Decision.MISSING
    if (privateControl(text) || privateControl(label) || unsafeGoal.containsMatchIn(text)) return Decision.MANUAL
    val search = searchIntent.containsMatchIn(goal)
    if (!editIntent.containsMatchIn(goal) && !search) return Decision.MANUAL
    if (consequentialControl(label) || externalAction.containsMatchIn(label)) return Decision.MANUAL
    if (search) {
        if (!searchLabels.any { label.mentions(it) } || !goal.requestsInAppSearch(text, app, startedHere)) {
            return Decision.MANUAL
        }
        return Decision.DIRECT
    }
    return if (goal.mentions(text)) Decision.REVIEW else Decision.MANUAL
}

private val politeStart = Regex("""^(?:(?:can|could|would|will) you +)?(?:please +)?""", RegexOption.IGNORE_CASE)
private val politeEnd = Regex("""(?: +(for me|please))?[.!?。！？]*$""", RegexOption.IGNORE_CASE)
private val nextInstruction = Regex(
    """(?:,? (?:and )?then |,? and (?=(?:open|show|tap|play|select|switch|scroll|go to|explain|summari[sz]e|describe|tell me|search (?:google|youtube) for)\b))""",
    RegexOption.IGNORE_CASE
)
private val localScope = Regex(
    """\b(?:my (?:files?|contacts?|photos?|messages?|notes?|device|phone|library|history|folders?)|this app|""" +
        """(?:in|from) (?:my |the )?(?:files?|contacts?|photos?|messages?|notes?|gallery|settings|app|library|history))\b|本机|通讯录|我的文件""",
    RegexOption.IGNORE_CASE
)

// A model cannot redirect a local query by finding another empty Search box.
private fun String.requestsInAppSearch(text: String, app: String, startedHere: Boolean): Boolean {
    if (localScope.containsMatchIn(text)) return false
    val request = replaceFirst(politeStart, "").replaceFirst(politeEnd, "")
    val name = Regex.escape(app)
    val query = Regex.escape(text)
    val verb = """(?:search(?: for)?|find|look up|filter(?: by)?)"""
    fun matches(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).matches(request)
    if (startedHere && matches("""$verb $query(?: (?:in this app|here))?|(?:搜索|查找|筛选) *$query""")) return true
    if (app.isBlank() || app == "Current app") return false
    return matches("""(?:open|launch|go to) $name,? (?:and )?(?:then )?$verb $query""") ||
        matches("""$verb $query (?:in|on) (?:my |the )?$name""") ||
        matches("""search (?:my |the )?$name for $query""") ||
        matches("""在 *$name *(?:中|里)?(?:搜索|查找|筛选) *$query""")
}

private val publicTopic = Regex(
    """(?:(?:i want to |i['’]d like to |i would like to )?(?:learn|read)(?: more)? about|""" +
        """(?:find|show)(?: me)? (?:some )?(?:info(?:rmation)?|articles?) (?:on|about)) (.+)""",
    RegexOption.IGNORE_CASE
)
private val watchTopic = Regex(
    """(?:(?:i want to |i['’]d like to |i would like to )?(?:watch|see)|""" +
        """(?:find|show)(?: me)?|(?:open )?youtube and (?:find|search(?: for)?)) (.+)""",
    RegexOption.IGNORE_CASE
)
private val videoPrefix = Regex("""^(?:(?:a|some|the) )?videos? (?:on|of|about|for) +""", RegexOption.IGNORE_CASE)
private val onYouTube = Regex(" on youtube$", RegexOption.IGNORE_CASE)

internal fun String.requestClauses() =
    nextInstruction.split(this).map { it.replaceFirst(politeStart, "").replaceFirst(politeEnd, "") }

private val launchPrefix = Regex("""^(?:(?:open|launch|go to|take me to|bring up) (?:the )?|(?:打开|启动) *)""", RegexOption.IGNORE_CASE)

internal const val NAVIGATION_VERB = "(?:open|show me|go to|take me to|switch to|select|tap)"
private const val TAB_VERB = "(?:$NAVIGATION_VERB|show|view)"
private val tabInApp = Regex("""$TAB_VERB [\p{L}\p{N}][\p{L}\p{N} ’'-]* tab in (.+)""", RegexOption.IGNORE_CASE)
private val locateInApp = Regex(
    """(?:where(?: is|['’]s)|point (?:to|out)|locate) [\p{L}\p{N}][\p{L}\p{N} ’'-]* in (.+)""",
    RegexOption.IGNORE_CASE
)

internal fun locationApp(goal: String): String? {
    val only = goal.requestClauses().singleOrNull() ?: return null
    val name = locateInApp.matchEntire(only)?.groupValues?.get(1) ?: return null
    return name.takeIf { requestedSettingsPage(goal) == null }
}

// Seeing a tab proves navigation only. The last request must end there.
internal fun String.endsAtTab(label: String, app: String): Boolean {
    val tab = Regex.escape(label)
    val where = Regex.escape(app)
    val destination = Regex(
        """(?:$TAB_VERB )?(?:the )?$tab(?: tab)?(?: in $where)?|""" +
            """(?:打开|显示|切换到?|转到|选择) *$tab(?:选项卡)?""",
        RegexOption.IGNORE_CASE
    )
    return destination.matches(requestClauses().last())
}

// An explicit app launch needs no controls or image from the previous app.
internal fun firstLaunch(goal: String, current: String, applications: List<String>): String? {
    if (applications.isEmpty()) return null
    val first = goal.requestClauses().first()
    val direct = first.replaceFirst(launchPrefix, "").takeUnless { it == first }
    val container = tabInApp.matchEntire(first)?.groupValues?.get(1) ?: locationApp(goal)
    return applications.singleOrNull { it.equals(direct, true) || it.equals(container, true) }
        ?.takeUnless { it.equals(current, true) }
}

internal fun firstSiteSearch(goal: String, only: Boolean = false): WebSearch? {
    if (localScope.containsMatchIn(goal)) return null
    val clauses = goal.requestClauses()
    if (only && clauses.size != 1) return null
    return webSearch(clauses.first(), requireSite = true)?.takeIf { it.agentDecision(goal) == Decision.DIRECT }
}

internal fun requiredSearches(goal: String): List<WebSearch> {
    if (localScope.containsMatchIn(goal)) return emptyList()
    return goal.requestClauses().mapIndexedNotNull { index, clause ->
        webSearch(clause, requireSite = index > 0)
    }
}

internal fun WebSearch.satisfies(request: WebSearch): Boolean {
    if (site != request.site) return false
    return query.equals(request.query, true) ||
        site == SearchSite.YOUTUBE && query.equals(request.query.replaceFirst(videoPrefix, ""), true)
}

internal fun WebSearch.agentDecision(goal: String, continuing: Boolean = false): Decision {
    if (!validWebQuery(query) || privateControl(query) || localScope.containsMatchIn(goal)) return Decision.MANUAL
    val requests = goal.requestClauses()
    // After navigation, "search" alone could mean the open app. Require an explicit destination.
    if (continuing && !editIntent.containsMatchIn(goal) && requests.drop(1).any { clause ->
            val search = webSearch(clause, requireSite = true)
            search?.site == site && search.query.equals(query, true)
        }) return Decision.DIRECT
    val request = requests.first()
    val explicit = webSearch(request)
    if (explicit != null && explicit.site != site) return Decision.MANUAL
    if (explicit?.query.equals(query, true)) return Decision.DIRECT
    // The model may omit a leading "videos of" but never part of the topic.
    val topic = when (site) {
        SearchSite.GOOGLE -> publicTopic.matchEntire(request)?.groupValues?.get(1)
        SearchSite.YOUTUBE -> {
            val subject = explicit?.query ?: watchTopic.matchEntire(request)?.groupValues?.get(1)
                ?.replaceFirst(onYouTube, "") ?: return Decision.MANUAL
            if (!request.mentions("YouTube") && !videoPrefix.containsMatchIn(subject)) return Decision.MANUAL
            if (subject.equals(query, true)) return Decision.DIRECT
            subject.replaceFirst(videoPrefix, "")
        }
    }
    return if (topic.equals(query, true)) Decision.DIRECT else Decision.MANUAL
}
