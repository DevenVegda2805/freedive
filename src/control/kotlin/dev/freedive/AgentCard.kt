package dev.freedive

import android.text.Spanned

private val metadataNames = setOf("date", "size", "details", "metadata", "summary", "subtitle")

// A standard title can name a reviewed parent, never an arbitrary sibling or second button.
internal fun ControlTarget.cardTitle(children: List<ControlTarget>): ControlTarget? {
    if (children.size !in 2..5 || !clickable || !available || editor || checked != null ||
        selected || scrollable || clickAction != null || node.viewId?.riskyControl() == true) return null
    val title = children.singleOrNull { it.node.viewId == "android:id/title" } ?: return null
    val roles = mutableSetOf<String>()
    for (child in children) {
        val role = child.node.viewId?.substringAfterLast('/') ?: return null
        if (!roles.add(role) || child != title && role !in metadataNames ||
            child.node.className != "android.widget.TextView" || !child.node.path.startsWith(node.path + ".") ||
            !child.available || child.actionable || child.editor || child.checked != null || child.selected ||
            child.caption != null || controlLabel(child.label) != child.label || !child.label.safeActionLabel() ||
            child.left < left || child.right > right || child.top < top || child.bottom > bottom ||
            child.left >= child.right || child.top >= child.bottom) return null
    }
    return title
}

// A clickable row can wrap several captions. Keep every caption and do not guess which is the title.
internal fun ControlTarget.wrapsCaptions(children: List<ControlTarget>): Boolean {
    if (!available || !clickable || label.isNotEmpty() || editor || checkable || selected || scrollable ||
        draggable || clickAction != null || holdAction != null || visualOnly || unsafeAction() ||
        mayChangeState() || children.size < 2) return false
    return children.all { child ->
        child.visibleName && !child.editor && !child.actionable && !child.selected && !child.checkable &&
            child.caption == null && child.clickAction == null && child.holdAction == null &&
            child.node.path.startsWith(node.path + ".") && !child.unsafeAction() && !child.mayChangeState() &&
            child.label.safeActionLabel() && controlLabel(child.label) == child.label &&
            child.left >= left && child.right <= right && child.top >= top && child.bottom <= bottom &&
            child.left < child.right && child.top < child.bottom
    }
}

// Only an unambiguous caption may identify the enclosing native click.
internal fun ControlScreen.captionParents(): Map<ControlTarget, ControlTarget> = buildMap {
    for (row in targets) {
        if (!row.hasDetails || row.label.isNotEmpty()) continue
        val children = targets.filter { it.node.path.startsWith(row.node.path + ".") }
        if (!row.wrapsCaptions(children)) continue
        for (child in children) {
            if (targets.singleOrNull { it.label.equals(child.label, true) } == child &&
                targets.count { it.node.source == child.node.source } == 1) put(child, row)
        }
    }
}

// These identities stay local. Returning always needs a new review.
internal data class ReturnPlace(val source: SelectionSource, val app: LaunchableApp)

internal data class ViewerRead(val title: String, val returnPlace: ReturnPlace?) {
    fun hasBody(page: AgentScreen) = page.items.any {
        !it.target.actionable && !it.target.loadingIndicator() && it.label != title
    }
}

private val lineBreak = Regex("""[\t\r\n]+""")
private val spaces = Regex(" +")

// Only a confirmed, read-only viewer can combine wrapped text. Check both ways of joining it.
internal fun documentLine(value: CharSequence): String? {
    if (value.length > 512 || value is Spanned && value.hasAmbiguousFormatting() ||
        !lineBreak.containsMatchIn(value)) return null
    fun join(separator: String) = controlLabel(spaces.replace(lineBreak.replace(value, separator), " "))
        ?.takeUnless(::verificationCue)
    join("") ?: return null
    return join(" ")
}

private val returnRequest = Regex(
    """(?:please )?(?:(?:go|take me) back to where (?:we were|I was)|(?:return|(?:go|take me) back|switch back) to (?:my |the )?(?:previous|last) app)[.!]?|请?回到(?:刚才|之前)的(?:应用|位置)[。！]?""",
    RegexOption.IGNORE_CASE
)

internal fun String.requestsReturn() = returnRequest.matches(this)
