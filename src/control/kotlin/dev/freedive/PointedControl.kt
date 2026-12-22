package dev.freedive

import java.security.MessageDigest

private val pointAgain = Regex(
    """(?:(?:please|now) )?(?:point (?:at|to)|highlight) (?:it|this|that|that one|that button)(?: again)?|""" +
        """(?:请|现在)?(?:指向|指出|标出)(?:它|这个|那个|那个按钮)""",
    RegexOption.IGNORE_CASE
)
private val neighbor = Regex(
    """(?:(?:no,? )?i meant |actually,? |point to |highlight )?the one (above|below) (?:it|that)|""" +
        """(?:不[，,]?)?(?:我说的是|指向)?(上|下)面那个""", RegexOption.IGNORE_CASE
)
private val please = Regex(""",? please$""", RegexOption.IGNORE_CASE)
private fun String.referenceWords() = trimEnd('.', '!', '。', '！').replace(please, "")

// A relative correction can move a pointer. It never presses the new item.
internal fun String.pointOffset(): Int {
    val match = neighbor.matchEntire(referenceWords()) ?: return 0
    return if (match.groupValues[1].equals("above", true) || match.groupValues[2] == "上") -1 else 1
}

private val activate = Regex(
    """(?:(?:please|now) )?(?:tap|open|press|select|activate) (?:it|this|that|that one|that button)|""" +
        """(?:请|现在)?(?:点击|按下|打开|选择)(?:它|这个|那个|那个按钮)""", RegexOption.IGNORE_CASE
)
private val visualQuestion = Regex(
    """what(?: is|'s) (?:on (?:my |this |the )?screen|visible(?: here)?)|what am i (?:looking at|seeing)|""" +
        """what does (?:it|(?:this|that)(?: message| sign| button| page| screen| label)?) say|which (?:one|button) should i (?:tap|press|use)|""" +
        """(?:我|这里|这|那)?(?:看到的是什么|屏幕上有什么|写的是什么|应该按哪个按钮)""", RegexOption.IGNORE_CASE
)

private val visibleSurface = Regex(
    """\b(?:on (?:my|the|this|your) (?:current )?(?:screen|display|page)|(?:this|the current) (?:screen|display))\b|""" +
        """\b(?:en (?:esta|mi) pantalla|sur (?:cet|mon) écran|auf (?:diesem|meinem) bildschirm)\b|当前屏幕|这个页面""",
    RegexOption.IGNORE_CASE
)
private val observationRequest = Regex(
    """^(?:(?:can|could|would|will) you )?(?:please )?(?:read|describe|explain|summari[sz]e|translate|""" +
        """tell me|what|which|where|how many|is there|are there|do you see|can you see|""" +
        """(?:puedes )?(?:leer|describir)|(?:peux-tu )?(?:lire|décrire)|was|lies)\b|^(?:请|帮我)?(?:读|描述|解释|翻译)""",
    RegexOption.IGNORE_CASE
)

internal fun String.requestsDescription() = observationRequest.containsMatchIn(this)

internal fun String.asksAboutScreen(): Boolean {
    val request = trimEnd('?', '？', '.', '。').replace('’', '\'').removeSuffix(" right now")
    if (visualQuestion.matches(request)) return true
    val words = controlLiteral.replace(request, " ")
    return visibleSurface.containsMatchIn(words) && words.requestsDescription()
}

internal fun String.screenAdviceOnly() = asksAboutScreen() || referenceAction() == ReferenceAction.POINT ||
    describedControl(this) == DescribedControl.POINT

// Asking how to act is different from asking Pip to carry out a polite request.
private val explanation = Regex(
    """^(?:(?:can|could|would) you )?(?:please )?(?:(?:tell|show) me |explain )?""" +
        """(?:how (?:to|(?:do|can|should|would) (?:i|we))|what (?:does|do|happens|would)|""" +
        """(?:which|what) (?:.+ )?(?:should|would) (?:i|we)|should (?:i|we)|recommend (?:which|what|how))\b|""" +
        """^(?:请问)?(?:我|我们)?(?:该|应该)?(?:怎么|如何)|^¿?cómo (?:puedo|se)|^wie kann ich\b""",
    RegexOption.IGNORE_CASE
)

internal fun String.asksForExplanation() = explanation.containsMatchIn(this)

private val pauseAgain = Regex("""(?:please )?pause(?: it| this)?|请?暂停(?:它)?""", RegexOption.IGNORE_CASE)

internal enum class ReferenceAction { POINT, TAP, PAUSE }

internal fun String.referenceAction(): ReferenceAction? {
    val request = referenceWords()
    return when {
        pointAgain.matches(request) || pointOffset() != 0 -> ReferenceAction.POINT
        activate.matches(request) -> ReferenceAction.TAP
        pauseAgain.matches(request) -> ReferenceAction.PAUSE
        else -> null
    }
}

// Keep one local binding. No page text, pixels or authorization travel with the next message.
internal class PointedControl private constructor(
    private val window: SelectionSource, val target: ControlTarget, private val context: ByteArray, private val image: ByteArray?,
    private val arrivingTab: Int? = null,
    private val arrival: Arrival? = null
) {
    constructor(page: AgentScreen, target: ControlTarget, frame: ScreenFrame?, fromLaunch: Boolean = false) : this(
        SelectionSource(page.source.windowId, page.source.packageName), target, page.signature(), frame?.image?.digest(),
        page.items.size.takeIf { fromLaunch && frame == null && page.source.tabGroupContains(target) },
        if (fromLaunch && frame == null && page.source.visionSafe && page.source.editorSizes.isEmpty() &&
            target.navigationOnly(page.source)) Arrival(page.source) else null
    )

    private class Arrival(source: ControlScreen) {
        val size = source.targets.size
        val signature = source.prefixDigest()

        private fun ControlScreen.prefixDigest() = buildString {
            append(windowBounds).append(tabRows)
            for (item in targets.take(size)) {
                append(item.label.length).append(':').append(item).append(drawingOrder[item.node.path])
            }
        }.digest()

        fun matches(screen: ControlScreen, target: ControlTarget) =
            screen.detachedNotice(size, target) && signature.contentEquals(screen.prefixDigest())
    }
    val visual get() = image != null

    fun belongsTo(source: SelectionSource) = window == source

    fun restored(screen: ControlScreen) = belongsTo(SelectionSource(screen.windowId, screen.packageName)) &&
        screen.editorSizes.isEmpty() && context.contentEquals(screen.forAgent("").signature()) &&
        screen.resolve(ControlStep.Point(target.label)) == target

    fun matches(frame: ScreenFrame) = image?.contentEquals(frame.image.digest()) == true

    // A launching app may publish the rest of the page before the next listening turn.
    fun beforeListening(screen: ControlScreen): PointedControl {
        val size = arrivingTab ?: return this
        if (!screen.visionSafe || !screen.tabGroupContains(target) || screen.editorSizes.isNotEmpty()) return this
        val page = screen.forAgent("")
        if (page.items.size <= size || page.items.drop(size).any {
                it.target.selected || it.target.node.navigationRole() || it.target.checkable
            }) return this
        val original = page.copy(items = page.items.take(size))
        if (resolve(original) == null) return this
        PipTiming.mark("reference_tab_settled")
        return PointedControl(page, target, null)
    }

    fun resolve(current: AgentScreen, pointing: Boolean = false): AgentItem? {
        val screen = current.source
        // A title grouped with metadata can guide a pointer, never a follow-up tap.
        if (target.hasDetails && (!pointing || target.caption == null || target.mediaDescription != null)) return null
        if (!belongsTo(SelectionSource(screen.windowId, screen.packageName)) ||
            screen.requiresPerson() || screen.editorSizes.isNotEmpty() ||
            !target.available || target.editor || target.label.isBlank()) return null
        if (!context.contentEquals(current.signature()) && arrival?.matches(screen, target) != true) {
            PipTiming.mark("reference_context_changed")
            return null
        }
        if (screen.resolve(ControlStep.Point(target.label)) != target) {
            PipTiming.mark("reference_target_changed")
            return null
        }
        return current.items.singleOrNull { it.target == target && it.label == target.label }
    }

    fun adjacent(current: AgentScreen, offset: Int): PointedControl? {
        if (offset != -1 && offset != 1 || resolve(current) == null) return null
        val row = target.listRow ?: return null
        val items = current.orderedRows() ?: return null
        if (items.getOrNull(row.index) != target) return null
        val next = items.getOrNull(row.index + offset) ?: return null
        return PointedControl(window, next, context, image)
    }
}

private fun AgentScreen.signature() = buildString {
    for (item in allRows) {
        append(item.label.length).append(':').append(item.label)
        append(item.flags()).append('\n')
    }
}.digest()

private fun String.digest() = MessageDigest.getInstance("SHA-256").digest(toByteArray())
