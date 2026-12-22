package dev.freedive

import kotlin.math.abs

private val pauseOnly = Regex(
    """(?:please )?pause(?: (?:it|this|playback|the (?:timer|stopwatch|video|music)))?[.!]?|请?暂停(?:播放)?[。！]?""",
    RegexOption.IGNORE_CASE
)
private val pauseControl = Regex("""pause(?: playback)?|暂停(?:播放)?""", RegexOption.IGNORE_CASE)
private val timeDisplay = Regex("""(?:[0-9]{1,3}:)?(?:[0-5][0-9]:)?[0-5][0-9]""")

internal fun ControlScreen.pauseButton(goal: String) = if (pauseOnly.matches(goal)) pauseButton() else null

private fun ControlScreen.pauseButton(): ControlTarget? {
    if (editorSizes.isNotEmpty() || searchField != null) return null
    return targets.singleOrNull { pauseControl.matches(it.label) }?.takeIf {
        it.available && it.clickable && !it.editor && it.checked == null && it.caption == null &&
            it.mediaDescription == null
    }
}

private fun String.seconds() = split(':').fold(0) { seconds, part -> seconds * 60 + part.toInt() }

internal fun ControlScreen.counterTick(fresh: ControlScreen?, pause: ControlTarget?, elapsed: Long): Boolean {
    return pause != null && fresh != null && pauseButton() == pause && fresh.pauseButton() == pause &&
        separateTick(fresh, pause, elapsed)
}

// The only difference may be one tick outside the requested control.
internal fun ControlScreen.separateTick(fresh: ControlScreen, target: ControlTarget, elapsed: Long): Boolean {
    if (requiresPerson() || fresh.requiresPerson() || target !in targets ||
        copy(targets = fresh.targets) != fresh || targets.size != fresh.targets.size) return false
    val index = targets.indices.singleOrNull { targets[it] != fresh.targets[it] } ?: return false
    val old = targets[index]
    return runningTick(old, fresh.targets[index], target, elapsed)
}

private fun runningTick(old: ControlTarget, now: ControlTarget, target: ControlTarget, elapsed: Long): Boolean {
    if (!old.available || old.editor || old.selected || old.checked != null ||
        old.caption?.let { it.className != "android.widget.TextView" || !it.path.startsWith(old.node.path + ".") } == true ||
        old.longClickable || old.scrollable || old.copy(label = now.label) != now ||
        old.left < target.right && old.right > target.left && old.top < target.bottom && old.bottom > target.top ||
        !timeDisplay.matches(old.label) || !timeDisplay.matches(now.label)) return false
    return abs(old.label.seconds() - now.label.seconds()).toLong() in 1..(1 + elapsed / 1000)
}

private val playbackClock = Regex(
    """(?:(\d{1,2}) hours? )?(\d{1,2}) minutes? (\d{1,2}) seconds? of """ +
        """(?:(\d{1,2}) hours? )?(\d{1,2}) minutes? (\d{1,2}) seconds?"""
)

private fun MatchResult.clockSeconds(index: Int): Int {
    val hours = groups[index]?.value?.toInt() ?: 0
    val minutes = groupValues[index + 1].toInt()
    val seconds = groupValues[index + 2].toInt()
    return if (minutes > 59 || seconds > 59) -1 else hours * 3600 + minutes * 60 + seconds
}

private val ControlTarget.playerRegion get() = node.path.substringBeforeLast('.', "").substringBeforeLast('.', "")

// A caption can shift one child index. The rest of the path and the native node must match.
private fun ControlTarget.atSameNode(next: ControlTarget, region: String, shift: Int? = null): Boolean {
    if (this == next) return true
    if (region.isEmpty() || !node.path.startsWith("$region.") || !next.node.path.startsWith("$region.")) return false
    val child = node.path.drop(region.length + 1).substringBefore('.').toIntOrNull() ?: return false
    val moved = next.node.path.drop(region.length + 1).substringBefore('.').toIntOrNull() ?: return false
    if (child == moved || abs(moved - child) > 2 || shift != null && moved - child != shift) return false
    if (caption != null && !caption.path.startsWith(node.path + ".")) return false
    fun ControlNode.shifted() = copy(path = path.replaceFirst("$region.$child", "$region.$moved"))
    return copy(node = node.shifted(), caption = caption?.shifted()) == next
}

internal fun AgentScreen.sameMenuButton(target: ControlTarget): AgentItem? {
    val region = source.targets.singleOrNull { playbackClock.matches(it.label) }?.playerRegion.orEmpty()
    return items.singleOrNull { target.atSameNode(it.target, region) }
        ?.takeIf { resultControl(it.target, null, results = true) == ResultControl.MENU }
}

private fun ControlTarget.overlaps(other: ControlTarget) =
    left < other.right && right > other.left && top < other.bottom && bottom > other.top

private fun ControlScreen.exceptCaptions(clock: ControlTarget, menu: ControlTarget?): List<ControlTarget> {
    // Keep every control and numeric readout. Only omit short, passive lines above the player clock.
    val region = clock.playerRegion
    if (region.isEmpty() || !clock.clickable) return targets
    val parent = clock.node.path.substringBeforeLast('.')
    return targets.filterNot {
        !it.actionable && !it.editor && it.available && it.checked == null && !it.selected && it.caption == null &&
            it.left >= clock.left && it.right <= clock.right && it.bottom <= clock.top &&
            it.top >= clock.top - (clock.bottom - clock.top) * 3 &&
            it.node.path.substringBeforeLast('.').let { path -> path == region || path == parent } &&
            it.label.any(Char::isLetter) && it.label.none(Char::isDigit) &&
            !it.label.riskyControl() && menu?.overlaps(it) != true
    }
}

// A preview can expose elapsed time, captions and a separate countdown.
internal fun ControlScreen.playbackTick(fresh: ControlScreen?, elapsed: Long, menu: ControlTarget? = null): Boolean {
    if (fresh == null || requiresPerson() || fresh.requiresPerson() || editorSizes.isNotEmpty() ||
        copy(targets = fresh.targets) != fresh) return false
    fun ControlScreen.clock() = targets.singleOrNull {
        it.available && !it.editor && it.checked == null && it.mediaDescription == null && playbackClock.matches(it.label)
    }
    val old = clock() ?: return false
    val now = fresh.clock() ?: return false
    if (menu?.overlaps(old) == true || old.copy(label = now.label) != now) return false
    val before = playbackClock.matchEntire(old.label) ?: return false
    val after = playbackClock.matchEntire(now.label) ?: return false
    val total = before.clockSeconds(4)
    val from = before.clockSeconds(1)
    val to = after.clockSeconds(1)
    if (from < 0 || to > total || total != after.clockSeconds(4) ||
        (to - from).toLong() !in 0..(1 + elapsed / 1000)) return false
    val first = exceptCaptions(old, menu)
    val second = fresh.exceptCaptions(now, menu)
    if (first.size != second.size || targets.size - first.size > 2 || fresh.targets.size - second.size > 2) return false
    val shift = fresh.targets.size - targets.size
    var countdown = false
    for (i in first.indices) {
        val row = first[i]
        val next = second[i]
        if (row == old && next == now || row.atSameNode(next, old.playerRegion, shift)) continue
        if (countdown || row.actionable || row.editor || row.checked != null || menu?.overlaps(row) == true ||
            !timeDisplay.matches(row.label) || !timeDisplay.matches(next.label) ||
            !row.copy(label = next.label).atSameNode(next, old.playerRegion, shift) ||
            abs(row.label.seconds() + from - total) > 1 || abs(next.label.seconds() + to - total) > 1 ||
            row.label.seconds() - next.label.seconds() != to - from) return false
        countdown = true
    }
    return true
}

private val duration = Regex(
    """\b(?:how long|elapsed|run time|duration|time (?:passed|remaining|left))\b|多久|经过多长|用时|时长""",
    RegexOption.IGNORE_CASE
)

internal fun String.asksDuration() = duration.containsMatchIn(this)

private val relativeDuration = Regex(
    """how long (?:did (?:it|that|this) (?:run|play|last|take)(?: for)?|was (?:it|that|this)(?: (?:running|playing))?)|""" +
        """how much time (?:passed|elapsed)|(?:what was )?the elapsed time|(?:刚才|它)?(?:运行了|播放了|用了)多久""",
    RegexOption.IGNORE_CASE
)

internal fun String.asksElapsed() = relativeDuration.matches(trimEnd('?', '？', '.', '。'))

private fun ControlTarget.readout() = available && !editor && !selected && checked == null &&
    (!actionable || caption?.className == "android.widget.TextView") && timeDisplay.matches(label)

internal fun AgentScreen.hasReadout() = items.any { it.target.readout() }

// A blinking value can defer an answer. Only its exact return can validate one.
internal fun ControlScreen.hiddenReadout(fresh: ControlScreen): Boolean {
    if (copy(targets = fresh.targets) != fresh || requiresPerson() || fresh.requiresPerson()) return false
    val time = targets.singleOrNull { it.readout() } ?: return false
    if (targets.size == fresh.targets.size + 1) return targets - time == fresh.targets
    if (targets.size != fresh.targets.size) return false
    val index = targets.indices.singleOrNull { targets[it] != fresh.targets[it] } ?: return false
    return targets[index] == time && fresh.targets[index] == time.copy(label = "", caption = null)
}

// Keep a review visible while one separate counter blinks. Dispatch still needs the original screen.
internal class StartReview(private val original: ControlScreen, private val start: ControlTarget) {
    private var alternate: ControlScreen? = null

    fun blink(before: ControlScreen, now: ControlScreen?): Boolean {
        if (before !== original || now == null) return false
        alternate?.let { return now == it }
        if (before.targets.size != now.targets.size || before.editorSizes.isNotEmpty() ||
            before.searchField != null || !start.label.equals("Start", true) || !start.clickable ||
            start.editor || start.checkable || before.targets.singleOrNull { it.node == start.node } != start) return false
        val display = when {
            before.hiddenReadout(now) -> before
            now.hiddenReadout(before) -> now
            else -> return false
        }.targets.singleOrNull { it.readout() } ?: return false
        if (display.overlaps(start) || display.checkable || display.longClickable || display.scrollable ||
            display.draggable || display.mediaDescription != null || display.hasDetails ||
            display.caption?.let { it.className != "android.widget.TextView" ||
                !it.path.startsWith(display.node.path + ".") } == true) return false
        alternate = now
        return true
    }
}

// Keep device identifiers and monotonic timestamps out of provider messages.
internal data class VerifiedInterval(
    val window: Int,
    val pause: PointedControl?,
    private val at: Long,
    val seconds: Long? = null,
    private val display: ControlTarget? = null
) {
    fun resolvePause(current: AgentScreen, now: Long): AgentItem? {
        val control = pause ?: return null
        if (now - at !in 0..600_000L || current.source.pauseButton() != control.target) return null
        val original = display ?: return control.resolve(current)
        val tick = current.items.singleOrNull { it.target.node == original.node } ?: return null
        if (tick.target == original) return control.resolve(current)
        if (!runningTick(original, tick.target, control.target, now - at)) return null
        // Compare the previous page with just the passing time normalized.
        val rows = current.items.map { if (it == tick) it.copy(label = original.label, target = original) else it }
        return control.resolve(current.copy(items = rows))
    }

    fun until(windowId: Int, button: ControlTarget, end: Long): VerifiedInterval? {
        if (window != windowId || pause?.target?.node != button.node || !pauseControl.matches(button.label)) return null
        val duration = end - at
        if (duration !in 1..600_000L) return null
        return VerifiedInterval(windowId, null, end, (duration + 500) / 1000)
    }

    companion object {
        fun start(page: AgentScreen, button: ControlTarget, at: Long): VerifiedInterval? {
            if (page.source.pauseButton() != button) return null
            val display = page.items.singleOrNull { timeDisplay.matches(it.label) && !it.target.editor }?.target
            return VerifiedInterval(page.source.windowId, PointedControl(page, button, null), at, display = display)
        }
    }
}
