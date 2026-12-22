package dev.freedive

private const val MAX_READOUT_PRESSES = 6

// Identity is checked separately. A new node id or a moving label alone is not an effect.
private data class Fact(
    val label: String, val role: String?, val enabled: Boolean, val checked: Boolean?,
    val selected: Boolean, val editable: Boolean, val position: ListRow?, val clickable: Boolean,
    val held: Boolean, val editor: Boolean, val focused: Boolean, val directions: Map<ScrollDirection, Int>
)

private fun ControlTarget.fact() =
    Fact(label, node.className, available, checked, selected, editable, listRow, clickable,
        longClickable, editor, editorFocused, scrollActions)

private fun ControlTarget.sameControl(other: ControlTarget?) =
    node.path == other?.node?.path && fact() == other.fact()

internal fun ControlScreen.sameEditorValues(other: ControlScreen) = editorSizes == other.editorSizes &&
    (editorSizes.isEmpty() || targets.mapNotNull { it.editorValue } == other.targets.mapNotNull { it.editorValue })

internal fun ControlScreen.sameContent(other: ControlScreen) =
    sameApp(other) && windowId == other.windowId && sameEditorValues(other) &&
        targets.map { it.fact() } == other.targets.map { it.fact() }

// Changes outside a scroll container say nothing about movement inside it.
internal fun ControlScreen.sameViewport(other: ControlScreen, pane: ControlTarget?): Boolean {
    if (pane == null) return sameContent(other)
    if (!sameApp(other) || windowId != other.windowId || !sameEditorValues(other)) return false
    val path = pane.node.path
    fun ControlScreen.contents() = targets.filter {
        it.node.path == path || it.node.path.startsWith("$path.")
    }.map { it.fact() }
    return contents() == other.contents()
}

// Replacement of the whole interaction surface makes inference obsolete. A layout pass alone does not.
internal fun ControlScreen.replacedBy(other: ControlScreen): Boolean {
    if (!sameApp(other) || windowId != other.windowId || !sameEditorValues(other) ||
        masks != other.masks || visionSafe != other.visionSafe || windowBounds?.rotation != other.windowBounds?.rotation)
        return true
    fun controls(screen: ControlScreen) = screen.targets.asSequence()
        .filter { it.actionable || it.checkable || it.selected || it.editor }
        .map { it.fact() }.toSet()
    val visible = controls(this)
    val current = controls(other)
    if (visible.isEmpty()) return current.isNotEmpty()
    return visible.none(current::contains)
}

// A keypad can change one readout while all its buttons stay exactly the same.
private fun ControlScreen.changedReadout(now: ControlScreen, button: ControlTarget): ControlTarget? {
    if (!sameApp(now) || windowId != now.windowId || windowBounds != now.windowBounds ||
        drawingOrder != now.drawingOrder || masks != now.masks || visionSafe != now.visionSafe ||
        !sameEditorValues(now) || targets.size != now.targets.size || button !in targets) return null
    val index = targets.indices.singleOrNull { targets[it] != now.targets[it] } ?: return null
    val old = targets[index]
    val row = now.targets[index]
    if (old == button || !old.visibleName || old.editor || old.actionable || old.checkable || old.selected ||
        row.label == old.label || !row.visibleName || row.listRow != button.listRow ||
        row.node.path.substringBeforeLast('.', "") != button.node.path.substringBeforeLast('.', "") ||
        row.top >= old.bottom || old.top >= row.bottom || row.left >= old.right || old.left >= row.right)
        return null
    return row.takeIf {
        old.copy(label = row.label, left = row.left, right = row.right, top = row.top, bottom = row.bottom) == row
    }
}

private data class ReadoutChange(val previous: String, val current: ControlTarget)

// A fixed button may update a sibling in place or rebuild the row. This only informs the next decision.
private fun ControlScreen.refreshedGroup(
    now: ControlScreen, button: ControlTarget, shown: Collection<ControlTarget>
): ReadoutChange? {
    if (!sameApp(now) || windowBounds != now.windowBounds || masks != now.masks || visionSafe != now.visionSafe ||
        drawingOrder != now.drawingOrder || layer != now.layer || searchField != now.searchField ||
        requiresPerson() || now.requiresPerson() || now.targets.any { it.loadingIndicator() } ||
        !sameEditorValues(now) || !button.visibleName || !button.clickable || button.checkable ||
        button.mayChangeState() || button.unsafeAction() || button.listRow != null || button.hasDetails ||
        button.draggable || button.scrollable || button !in targets) return null
    val parent = button.node.path.substringBeforeLast('.', "")
    if (parent.isEmpty()) return null
    fun member(t: ControlTarget) = t.node.path.substringBeforeLast('.', "") == parent
    val group = targets.filter(::member)
    val next = now.targets.filter(::member)
    if (group.size < 2 || group.size != next.size ||
        targets.filterNot(::member) != now.targets.filterNot(::member)) return null
    var changed: ReadoutChange? = null
    for (i in group.indices) {
        val old = group[i]
        val fresh = next[i]
        if (!old.visibleName || old.editor || old.checkable ||
            old.selected || old.unsafeAction() || fresh.unsafeAction() || !fresh.visibleName ||
            old != button && old.actionable) return null
        val rebound = old.copy(node = old.node.copy(source = fresh.node.source),
            caption = old.caption?.copy(source = fresh.caption?.source ?: return null))
        if (rebound == fresh) continue
        val margin = maxOf(button.bottom - button.top, old.bottom - old.top)
        if (changed != null || old == button || old !in shown || old.label.equals(fresh.label, true) || old.loadingIndicator() ||
            old.listRow != null || old.hasDetails || old.right <= fresh.left || old.left >= fresh.right ||
            old.bottom < button.top - margin || old.top > button.bottom + margin ||
            old.right < button.left - margin || old.left > button.right + margin ||
            rebound.copy(label = fresh.label, left = fresh.left, right = fresh.right) != fresh) return null
        changed = ReadoutChange(old.label, fresh)
    }
    return changed
}

internal class PipEffect(
    val action: PipTool,
    val before: ControlScreen?,
    val subject: ControlTarget?,
    val after: ControlScreen,
    val entered: Boolean = false,
    val movedKeyboard: Boolean = false,
    val pixels: PipPixels? = null,
    private val watch: PipReadout? = null,
    val submittedSearch: String? = null,
    private val priorEntry: VerifiedEntry? = null,
    private val returning: ControlScreen? = null,
    private val submittedValues: List<String> = emptyList(),
    private val shown: Collection<ControlTarget> = emptyList()
) {
    private val facts = before?.targets?.mapTo(hashSetOf()) { it.fact() }.orEmpty()
    private val changedWindow = before == null || before.windowId != after.windowId ||
        before.packageName != after.packageName
    val openedPanel = before != null && after.panelOver(before)
    private val changed = after.targets.filter { it.available && it.fact() !in facts }
    private val present = after.targets.mapTo(hashSetOf()) { it.fact() }
    private val removed = before?.targets.orEmpty().filter { it.available && it.fact() !in present }
    private val replacement = subject?.let { old ->
        changed.singleOrNull { it.node == old.node } ?: changed.singleOrNull {
            it.actionable && old.contains((it.left + it.right) / 2, (it.top + it.bottom) / 2)
        }
    }
    private val direct = !changedWindow && subject != null && replacement != null &&
        (subject.node == replacement.node || subject in removed) && subject.fact() != replacement.fact()
    // A relabeled transport button now advertises the next operation, not the current state.
    val switchedControl = replacement?.takeIf { next ->
        val old = subject ?: return@takeIf false
        direct && !changedWindow && action is PipTool.Touch && !action.hold &&
            old.clickable && next.clickable && old.visibleName && next.visibleName &&
            old.listRow == null && next.listRow == null && old.operation() != null &&
            next.operation() != null && old.operation() != next.operation() &&
            old.node.className == next.node.className && old.node.viewId == next.node.viewId &&
            old.contains((next.left + next.right) / 2, (next.top + next.bottom) / 2) &&
            old.label.length <= 60 && next.label.length <= 60 && safeReplyText(old.label) && safeReplyText(next.label)
    }
    val viewportOnly = action is PipTool.Scroll || action is PipTool.Swipe
    // The contents underneath a closed dialog can predate the action.
    private val previous = returning?.targets.orEmpty().mapTo(hashSetOf()) { it.fact() }
    private val leftForm = submittedValues.isNotEmpty() && before != null &&
        (changedWindow || before.editorSizes.size > after.editorSizes.size)
    private fun resultRow(item: ControlTarget): Boolean {
        if (item.fact() in previous) return false
        if (!leftForm) return true
        return item.visibleName && !item.editor && submittedValues.any { value ->
            item.label.mentions(value) && (item.label == value || value.count(Char::isLetterOrDigit) >= 3) &&
                after.targets.count { it.visibleName && !it.editor && it.label.mentions(value) } == 1
        }
    }
    val waitingForResult get() = leftForm && changed.none(::resultRow)

    fun partialReceipt(cited: List<ControlTarget>): String? {
        if (!leftForm || submittedValues.all { value -> cited.any { it.label.mentions(value) } }) return null
        return cited.firstOrNull { it in changed && resultRow(it) }?.label
    }
    // Selecting a tab also replaces the page below it. That content is not evidence of an edit.
    val selection = replacement?.takeIf {
        !viewportOnly && direct && !changedWindow && it.selected && subject != null && !subject.selected &&
            it.node == subject.node && it.label == subject.label && it.visibleName
    }
    val readout = if (!changedWindow && watch is PipReadout.Row) watch.changedOn(after)?.takeIf { row ->
        subject == null || row.node == subject.node || direct && row.listRow == subject.listRow &&
            row.node.path.substringBeforeLast('.', "") == subject.node.path.substringBeforeLast('.', "") ||
            before?.changedReadout(after, subject) == row
    } else null
    // An inline editor can close and update an existing label without creating a new node.
    private val displayedEntry = if (priorEntry != null && before != null && !changedWindow &&
        before.searchField == null && !priorEntry.target.isSearchControl() && subject != null &&
        before.editorSizes.size > after.editorSizes.size && after.targets.none {
            it.node == subject.node || it.node == priorEntry.target.node
        }) changed.singleOrNull {
        !it.editor && it.visibleName && it.label == priorEntry.text &&
            before.targets.none { old -> old.label == it.label }
    } else null
    // A rotating banner can change both its text and its click label in place.
    private val navigated = changedWindow || direct || readout != null || displayedEntry != null ||
        (subject == null || subject in removed) &&
        removed.any { old -> old.actionable && after.targets.none { it.node == old.node } } &&
        changed.any { new ->
            (new.actionable || new.visibleName && after.targets.none { it.actionable }) &&
                before?.targets?.none { it.node == new.node } == true
        }

    // A result pane can replace both the control and the status it was watching.
    val replacedReadout = watch is PipReadout.Row && readout == null && navigated && before != null &&
        before.sameApp(after) && before.sameEditorValues(after) && subject != null &&
        action is PipTool.Touch && !action.hold && submittedValues.isEmpty() &&
        !subject.mayChangeState() && !subject.unsafeAction() &&
        after.targets.none { it.node == subject.node || it.node == watch.target.node } &&
        changed.any { it.actionable && !it.editor && it.available }

    fun stablePanel(): Boolean {
        val page = before ?: return false
        val pressed = subject ?: return false
        if (changedWindow || page.windowBounds != after.windowBounds || page.masks != after.masks ||
            !page.sameEditorValues(after) || page.visionSafe != after.visionSafe) return false
        if (pixels != null) return !pixels.transition && page.stillMatches(after)
        if (!direct && readout != null) return page.changedReadout(after, pressed) == readout
        if (!direct || replacement?.node != pressed.node || page.drawingOrder != after.drawingOrder) return false
        val value = readout?.takeIf { !it.actionable && !it.checkable && !it.selected && !it.editor }
        fun others(screen: ControlScreen) = screen.targets.filter {
            it.node != pressed.node && it.node != value?.node
        }
        return others(page) == others(after)
    }

    val observed = when (action) {
        is PipTool.Open -> true
        is PipTool.Type -> entered
        is PipTool.Key -> movedKeyboard || navigated || action.key == PipKey.SEARCH &&
            removed.any { !it.editor } && changed.any { !it.editor && it.label.isNotBlank() }
        is PipTool.Scroll, is PipTool.Swipe -> before != null && !before.sameViewport(after, subject)
        else -> when (watch) {
            is PipReadout.Row -> readout != null || replacedReadout
            is PipReadout.Area -> pixels != null
            null -> navigated || pixels != null
        }
    }

    // An inline form or menu can open without replacing the button that revealed it.
    private val revealed = if (observed || before == null ||
        action !is PipTool.Touch && action !is PipTool.At) emptyList() else changed.filter { option ->
        option.visibleName && before.targets.none { it.node == option.node }
    }
    private val choices = revealed.filter { !it.editor && (it.clickable || it.checkable) }
        .groupBy { it.node.path.substringBeforeLast('.', "") }.values
        .filter { group -> group.distinctBy { it.label }.size > 1 }.flatten()
    private val fields = revealed.filter { it.editor && it.editable }
    val expanded get() = choices.isNotEmpty() || fields.isNotEmpty()
    private val updatedRow = if (!observed && !expanded && submittedValues.isEmpty() && before != null &&
        action is PipTool.Touch && !action.hold && subject != null && watch !is PipReadout.Area)
        before.refreshedGroup(after, subject, shown)?.takeIf {
            watch !is PipReadout.Row || it.current.node.path == watch.target.node.path
        } else null
    val previousReadout = updatedRow?.previous
    val refreshed = updatedRow?.current
    val uncertain get() = !observed && !expanded && !viewportOnly && refreshed == null
    val retainedEntry get() = priorEntry.takeIf { movedKeyboard }

    fun samePanelAs(prior: PipEffect): Boolean {
        if (!expanded || !prior.expanded || after.windowId != prior.after.windowId ||
            !after.sameApp(prior.after)) return false
        val panel = choices + fields
        val anchors = (prior.choices + prior.fields).filter { old ->
            panel.any { it.node == old.node && it.label == old.label }
        }.map { it.node.path.substringBeforeLast('.', "") }
        return panel.all { it.node.path.substringBeforeLast('.', "") in anchors }
    }

    fun allowsNext(tool: PipTool, target: ControlTarget?) = !expanded || tool == PipTool.Key(PipKey.BACK) ||
        tool is PipTool.Touch && !tool.hold && target in choices || tool is PipTool.Type && target in fields

    fun withObservation(current: ControlScreen) =
        PipEffect(action, before, subject, current, entered, movedKeyboard, pixels, watch, submittedSearch, priorEntry,
            returning, submittedValues, shown)

    fun lateReadout(current: ControlScreen): Boolean = watch == null && pixels == null &&
        action is PipTool.Touch && !action.hold && direct && selection == null && replacement != null &&
        replacement.node == subject?.node && after.changedReadout(current, replacement) != null

    // A changing readout can accompany a stable state change on the control we pressed.
    fun continuingState(current: ControlScreen): ControlTarget? {
        val display = readout ?: return null
        val control = replacement ?: return null
        if (action !is PipTool.Touch || action.hold || !direct || selection != null ||
            control.node == display.node || control.editor || !control.visibleName || !control.clickable ||
            control.label.length > 64 || !safeReplyText(control.label) ||
            control.listRow != null || display.listRow != null || display.checkable || display.selected) return null
        val next = (watch as? PipReadout.Row)?.changedOn(current) ?: return null
        if (display.label == next.label || display.copy(label = next.label) != next) return null
        val updated = after.targets.map { if (it == display) next else it }
        return control.takeIf { after.copy(targets = updated).stillMatches(current) }
    }

    fun broughtIntoView(row: ControlTarget, screen: ControlScreen): Boolean {
        val expected = (action as? PipTool.Scroll)?.show ?: return false
        val pane = subject ?: return false
        if (changedWindow || !observed || !after.stillMatches(screen) || row !in changed ||
            !row.visibleName || row.editor || !row.label.equals(expected, true)) return false
        return before?.targets?.none { it.label.equals(expected, true) } == true &&
            screen.targets.count { it.label.equals(expected, true) } == 1 &&
            row.node.path.startsWith(pane.node.path + ".") && screen.targets.any { it.node == pane.node }
    }

    fun evidence(rows: PipRows): List<Int> {
        if (!observed || openedPanel || viewportOnly || action is PipTool.Open || pixels?.transition == true || movedKeyboard && !navigated ||
            after.windowId != rows.screen.windowId ||
            after.packageName != rows.screen.packageName) return emptyList()
        if (selection != null) return listOfNotNull(selection.takeIf(::resultRow)?.let(rows::id))
        if (watch != null) return listOfNotNull(readout?.takeIf(::resultRow)?.let(rows::id))
        if (displayedEntry != null) return listOfNotNull(displayedEntry.takeIf(::resultRow)?.let(rows::id))
        return rows.targets.filterValues {
            it.label.isNotEmpty() && resultRow(it) && (entered && it.node == subject?.node ||
                it in changed && (!direct || it == replacement || !it.actionable && !it.checkable))
        }.keys.toList()
    }
}

internal class PipProgress(private val goal: String) {
    val fields = PipForm()
    private val steps = ArrayDeque<String>()
    private var lastCall: PipTool? = null
    private var lastPage: ControlScreen? = null
    private var repetitions = 0
    private var lastLook: List<Int>? = null
    private var pictured = false
    private data class Attempt(
        val tool: PipTool, val screen: ControlScreen?, val target: ControlTarget?, val visualStep: Int
    )
    private val attempts = mutableListOf<Attempt>()
    // Keep the last view under each panel, even when the panel appeared without a tap.
    private val views = mutableMapOf<Int, ControlScreen>()
    private val panelParents = mutableMapOf<Int, Int>()
    private var foreground: ControlScreen? = null
    val canFollowPanel get() = lastEffect?.let {
        !it.entered && it.retainedEntry == null && !it.uncertain && !it.waitingForResult
    } != false

    fun mayFollow(source: SelectionSource, screen: ControlScreen): Boolean {
        val from = foreground ?: return false
        if (from.windowId != source.windowId || from.packageName != source.packageName) return false
        return screen.panelOver(from) || panelParents[from.windowId] == screen.windowId && from.panelOver(screen)
    }

    fun panelChanged() {
        lastEffect = null
        feedback = "The app changed panels during planning. The pending decision was discarded. " +
            "Use only the current controls. This transition proves no outcome."
    }

    // Route memory belongs to this goal. Match current controls again, never replay a historical id.
    fun triedHere(rows: PipRows): List<Int> = attempts.flatMap { attempt ->
        val target = attempt.target ?: return@flatMap emptyList()
        if (attempt.visualStep != visualStep || attempt.tool !is PipTool.Touch || attempt.tool.hold ||
            attempt.screen?.sameContent(rows.screen) != true) return@flatMap emptyList()
        val cell = rows.screen.cellOf(target) ?: return@flatMap listOfNotNull(rows.id(target))
        rows.targets.filterValues { rows.screen.cellOf(it) == cell && it in rows.gestures }.keys
    }.distinct()
    fun returningTo(before: ControlScreen, after: ControlScreen): ControlScreen? {
        if (before.windowId == after.windowId || before.packageName != after.packageName) return null
        return views[after.windowId]?.takeIf { it.sameApp(after) }
    }
    private val notes = ArrayDeque<PipNote>()
    val observations get() = notes.toList()
    private var visualStep = 0
    val history get() = steps.toList()
    var plan: List<String> = emptyList()
        private set
    var strategy: String? = null
        private set
    private var declared = 0
    private data class Receipt(val window: Int, val node: ControlNode, val value: Fact)
    private fun PipRows.receipt(target: ControlTarget) = Receipt(screen.windowId, target.node, target.fact())
    private val receipts = mutableMapOf<Int, Set<Receipt>>()
    private var creditedStep: Int? = null
    val verifiedSteps get() = receipts.keys.sorted()
    val pending get() = (1 until plan.size).filterNot { it in receipts }
    var mode: PipMode? = null
        private set
    var lastEffect: PipEffect? = null
        private set
    var feedback: String? = null
    var dispatched = false
        private set

    val leavingDraft get() = (lastEffect?.action as? PipTool.Type)?.leave == true

    fun entry(draft: Boolean = false): VerifiedEntry? {
        val effect = lastEffect ?: return null
        if (!effect.entered) return if (draft) null else effect.retainedEntry
        val typed = effect.action as? PipTool.Type ?: return null
        if (draft != typed.leave || draft && effect.after.searchField?.node == effect.subject?.node) return null
        return VerifiedEntry(effect.subject ?: return null, typed.text)
    }

    private fun same(first: ControlScreen?, second: ControlScreen?) =
        if (first == null || second == null) first == second else first.sameContent(second)

    fun accept(proposal: PipProposal, view: PipView?): Boolean {
        val tool = proposal.tool
        val page = view?.rows?.screen
        val prior = lastEffect
        if (prior?.refreshed != null && tool is PipTool.Touch &&
            view?.rows?.targets?.get(tool.ref)?.sameControl(prior.subject) == true) {
            if (view.rows.id(prior.refreshed) == null)
                throw PipRetry("Inspect the full view and compare the updated readout before continuing.")
            if (proposal.remainingTaps.isNotEmpty() || proposal.following.isNotEmpty())
                throw PipRetry("Inspect the result after each press. Do not queue steps while exploring.")
        }
        val ids = view?.rows?.targets?.keys?.toList()
        val picture = view?.frame != null
        val sameCall = if (tool is PipTool.Look && lastCall is PipTool.Look)
            ids == lastLook && picture == pictured else lastCall == tool
        repetitions = if (sameCall && same(page, lastPage)) repetitions + 1 else 1
        lastPage = page
        lastLook = ids
        pictured = picture
        lastCall = tool
        if (repetitions >= 6) return false
        if (proposal.strategy != null) strategy = proposal.strategy
        // Routes may change. Omitting an outcome does not satisfy it.
        if (proposal.plan.size > plan.size && proposal.plan.take(plan.size) == plan) plan = proposal.plan
        // A clarified target can omit the mode. Lock the choice at the first dispatch.
        if (!dispatched && tool !is PipTool.Look && mode != proposal.mode) {
            // Reading an existing row never establishes an action outcome.
            receipts.clear()
            mode = proposal.mode
        }
        return true
    }

    fun collect(rows: PipRows, proposal: PipProposal, cited: List<Int>) {
        // While reading without a plan, citations are notes. They never create a receipt.
        if (mode == PipMode.READ && plan.isEmpty() && proposal.tool !is PipTool.Finish) {
            return remember(rows, cited)
        }
        if (proposal.checks.isNotEmpty()) check(rows, proposal.checks)
        if (proposal.remember.isNotEmpty()) remember(rows, proposal.remember)
    }

    private fun check(rows: PipRows, checks: List<List<Int>>) {
        val effect = lastEffect
        val evidence = effect?.evidence(rows).orEmpty()
        // A button and its readout can both change in response to a single operation.
        if (mode == PipMode.ACT && (checks.size != 1 ||
                creditedStep != null && creditedStep != checks.single().first())) {
            throw PipRetry("Use a separate observed action for each requested change.", R.string.agent_unverified)
        }
        val claims = checks.associate { check ->
            val step = check.first()
            val ids = check.drop(1)
            val targets = ids.map(rows::target)
            val outcome = plan.getOrNull(step - 1)
            val action = effect?.action
            val supported = when {
                mode == PipMode.READ -> true
                step > declared -> false
                action is PipTool.Open -> action.search == null && effect.after.sameApp(rows.screen) &&
                    outcome.equals(rows.page.app, true)
                effect?.selection != null -> outcome.equals(effect.selection.label, true) &&
                    ids.singleOrNull() in evidence
                else -> ids.any { it in evidence }
            }
            val entry = effect?.entered == true && mode == PipMode.ACT &&
                targets.singleOrNull()?.node in fields.visible(rows.screen)
            if (step !in 1 until plan.size || !entry && targets.any { it.editor || !it.visibleName } || !supported) {
                throw PipRetry("Cite current result rows for an earlier plan step. The final step uses finish proof.",
                    R.string.agent_unverified)
            }
            step to targets.mapTo(mutableSetOf()) { rows.receipt(it) }
        }
        val used = mutableSetOf<Receipt>()
        if (claims.any { (step, values) ->
                receipts[step]?.let { it != values } == true ||
                    values.any { value ->
                        !used.add(value) || receipts.any { (other, old) -> other != step && value in old }
                    }
            }) throw PipRetry("Each outcome needs distinct evidence.", R.string.agent_unverified)
        for ((step, values) in claims) {
            if (receipts.put(step, values) == null) {
                if (mode == PipMode.ACT) creditedStep = step
                PipTiming.mark("step_evidence")
            }
        }
    }

    fun looking(view: PipView?) {
        if (repetitions < 2 || view == null) return
        val detail = when {
            view.rows.omitted > 0 -> "More rows are available with full."
            !view.rows.screen.visionSafe && !view.rows.screen.canMaskPicture ->
                "Images are unavailable here. Use visible rows only."
            else -> "All available details are shown."
        }
        feedback = "Unchanged observation. $detail Choose another strategy or describe the obstacle."
    }

    fun dispatched(tool: PipTool, page: ControlScreen?, target: ControlTarget? = null) {
        PipTiming.mark("dispatch_accepted")
        if (page != null) views[page.windowId] = page
        attempts.add(Attempt(tool, page, target, visualStep))
        dispatched = true
        lastEffect = null
    }

    // References change when a menu closes and reopens. Bind first, then compare the operation.
    fun checkDispatch(tool: PipTool, page: ControlScreen?, target: ControlTarget? = null) {
        val prior = lastEffect
        if (prior?.refreshed != null && target != null && target.sameControl(prior.subject) && tool.isContact()) {
            if (tool !is PipTool.Touch || tool.hold || !prior.after.stillMatches(page))
                throw PipRetry("The previous readout no longer supports this press. Inspect the current results.",
                    R.string.pip_no_effect)
            val presses = attempts.count { it.screen?.sameApp(prior.after) == true && target.sameControl(it.target) }
            if (presses >= MAX_READOUT_PRESSES)
                throw PipRetry("Repeated navigation reached its limit. Use a different route or explain what is missing.",
                    R.string.pip_no_effect)
        }
        if (target != null && tool.isContact() && prior?.switchedControl == target &&
            prior.after.windowId == page?.windowId && prior.after.packageName == page.packageName &&
            !goal.mentions(target.label)) {
            PipTiming.mark("reverse_blocked")
            throw PipRetry("That is the same button, now offering a different action. Pressing it can undo the result. " +
                "Inspect controlChange, cite its current id in done if the goal is met or try a different route.",
                R.string.agent_unverified)
        }
        if (lastEffect?.allowsNext(tool, target) == false) {
            throw PipRetry("Use a newly visible choice or empty field by id, or go back.",
                R.string.pip_no_effect)
        }
        val cell = target?.let { page?.cellOf(it) }
        val repeated = attempts.any { (previous, screen, last, step) ->
            if (tool is PipTool.Open && tool.search != null && previous is PipTool.Open &&
                tool.name.equals(previous.name, true) && tool.search == previous.search) return@any true
            if (step != visualStep) return@any false
            if ((tool is PipTool.Scroll || tool is PipTool.Swipe) && page != null && screen != null) {
                if (!page.sameViewport(screen, target)) return@any false
            } else if (!same(page, screen)) return@any false
            when {
                cell != null && last != null && tool.isContact() && previous.isContact() ->
                    screen?.cellOf(last)?.node?.path == cell.node.path
                target != null && last != null && tool.isContact() && previous.isContact() ->
                    target.sameControl(last) && previous.isHold() == tool.isHold()
                tool is PipTool.At && previous is PipTool.At ->
                    kotlin.math.abs(tool.x - previous.x) <= 12 && kotlin.math.abs(tool.y - previous.y) <= 12
                tool is PipTool.Scroll && previous is PipTool.Scroll ->
                    tool.move == previous.move && target?.node?.path == last?.node?.path
                tool is PipTool.Swipe && previous is PipTool.Swipe ->
                    tool.direction == previous.direction && target?.node?.path == last?.node?.path
                else -> previous == tool
            }
        }
        if (!repeated) return
        PipTiming.mark("duplicate_blocked")
        throw PipRetry("Already tried on this screen. Use a different route or explain the obstacle.",
            R.string.pip_no_effect)
    }

    private fun PipTool.isContact() = this is PipTool.Touch || this is PipTool.At
    private fun PipTool.isHold() = this is PipTool.Touch && hold

    // Keep only actual, rechecked row values. Never use a note as a new action target.
    private fun remember(rows: PipRows, ids: List<Int>) {
        val entry = rows.note(ids)
        if (entry == notes.lastOrNull()) return
        while (notes.size >= 6 || notes.sumOf { it.rows.size } + entry.rows.size > 48) notes.removeFirst()
        notes.addLast(entry)
    }

    private fun Receipt.reverted(screen: ControlScreen): Boolean {
        if (mode != PipMode.ACT || value.checked == null || window != screen.windowId) return false
        val current = screen.targets.singleOrNull { it.node == node && it.label == value.label } ?: return false
        return current.checked != value.checked
    }

    fun stillHolds(screen: ControlScreen) = fields.exact(screen) &&
        receipts.values.none { verified -> verified.any { it.reverted(screen) } }

    fun reconcile(screen: ControlScreen, waited: Boolean) {
        if (!fields.exact(screen)) throw PipStop(R.string.pip_edit)
        foreground?.let { if (screen.panelOver(it)) panelParents[screen.windowId] = it.windowId }
        foreground = screen
        views[screen.windowId] = screen
        val reversed = receipts.filterValues { verified -> verified.any { it.reverted(screen) } }.keys
        if (reversed.isNotEmpty()) {
            receipts.keys.removeAll(reversed)
            feedback = "Steps ${reversed.joinToString()} changed back. Inspect the current states before continuing."
            PipTiming.mark("step_reverted")
        }
        val prior = lastEffect ?: return
        if (!prior.uncertain && !prior.expanded && !prior.waitingForResult && !(waited && prior.lateReadout(screen))) return
        if (prior.after.stillMatches(screen)) return
        val updated = prior.withObservation(screen)
        if (prior.expanded) {
            if (updated.samePanelAs(prior)) lastEffect = updated
            return
        }
        if (updated.uncertain || updated.waitingForResult) return
        lastEffect = updated
        feedback = if (updated.expanded) "A panel opened. Use a new choice or empty field by id or go back."
            else "A delayed change is now visible. Check the result before proceeding."
        PipTiming.mark(if (updated.expanded) "choices_appeared" else "delayed_effect")
    }

    fun record(description: String, effect: PipEffect) {
        fields.observe(effect)
        lastEffect = effect
        declared = plan.size
        creditedStep = null
        if (effect.pixels?.transition == false) {
            visualStep++
            repetitions = 0
        }
        val result = when {
            effect.action is PipTool.Open -> "foreground verified"
            effect.viewportOnly && effect.observed -> "view changed, no selection or edit verified"
            effect.selection != null -> "selection verified, new page is context only"
            effect.switchedControl != null -> "button now offers ${effect.switchedControl.label}, check whether that confirms the requested state"
            effect.entered -> "exact entry verified"
            effect.movedKeyboard -> "keyboard closed"
            effect.openedPanel -> "dialog opened, inspect the current controls before continuing"
            effect.replacedReadout -> "a new view replaced the watched control, inspect it before continuing"
            effect.waitingForResult -> "form closed, saved values not yet visible"
            effect.pixels?.transition == true -> "new view visible, outcome unknown"
            effect.pixels != null -> "display changed, inspect the new value"
            effect.observed -> "observed change, check the result"
            effect.refreshed != null -> "related row refreshed, inspect the new value before continuing"
            effect.expanded -> "panel opened, use a new choice or empty field by id or go back"
            else -> "no confirmed effect, do not repeat"
        }
        if (steps.size >= AGENT_HISTORY_LIMIT) steps.removeFirst()
        steps.addLast("$description ($result)")
        feedback = if (effect.observed && !effect.waitingForResult) null else result
    }

    fun continuingState(rows: PipRows): Int? {
        if (mode != PipMode.ACT || pending.isNotEmpty()) return null
        return lastEffect?.continuingState(rows.screen)?.let(rows::id)
    }

    fun supports(finish: PipTool.Finish, rows: PipRows, imageVerified: Boolean): Boolean {
        if (pending.isNotEmpty()) throw PipRetry("Plan steps ${pending.joinToString()} need evidence. " +
            "Use check with current rows before finishing.", R.string.agent_unverified)
        if (finish.visual && !imageVerified) return false
        if (!finish.visual && (finish.proof.isEmpty() || finish.proof.any { id ->
                val target = rows.targets[id]
                target == null || !target.available || target.label.isBlank() || target.editor && lastEffect?.entered != true
            })) return false
        if (lastEffect?.uncertain == true) return false
        if (finish.answer) return mode != PipMode.ACT && mode != PipMode.OPEN
        val effect = lastEffect ?: return false
        if (mode != PipMode.ACT || !effect.observed || effect.viewportOnly || effect.entered || creditedStep != null) return false
        effect.submittedSearch?.let { query ->
            val resultsOnly = when (val action = effect.action) {
                is PipTool.Open -> action.resultsOnly
                is PipTool.Key -> action.resultsOnly
                else -> false
            }
            if (!resultsOnly || !effect.after.sameApp(rows.screen) || rows.page.searchInProgress() ||
                rows.page.emptyResults() || !rows.page.hasSearchResult(query)) return false
            val targets = finish.proof.map(rows::target).filter { target ->
                receipts.values.none { rows.receipt(target) in it }
            }
            // A heading alone, a text field and a different result elsewhere on the page are insufficient.
            val cited = rows.page.allRows.filter { it.target in targets }
            return AgentScreen(rows.screen, rows.page.app, cited).hasSearchResult(query)
        }
        if (effect.action is PipTool.Open) return false
        if (effect.selection != null && (finish.visual ||
                plan.isNotEmpty() && !plan.last().equals(effect.selection.label, true))) return false
        if (finish.visual) return effect.pixels?.covers(finish.area) == true
        val stateId = continuingState(rows)
        val evidence = if (stateId == null) effect.evidence(rows) else {
            if (finish.proof.singleOrNull() != stateId) return false
            listOf(stateId)
        }
        return finish.proof.any { id ->
            id in evidence && receipts.values.none { rows.receipt(rows.target(id)) in it }
        }
    }
}
