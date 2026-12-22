package dev.freedive

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal val InkBox.centerX get() = left + width / 2
internal val InkBox.centerY get() = top + height / 2

internal fun InkBox.fit(x: Int, y: Int, width: Int, height: Int): InkBox {
    val x0 = x.coerceIn(left, right - width)
    val y0 = y.coerceIn(top, bottom - height)
    return InkBox(x0, y0, x0 + width, y0 + height)
}

internal fun InkBox.overlap(other: InkBox): Int {
    val w = min(right, other.right) - max(left, other.left)
    val h = min(bottom, other.bottom) - max(top, other.top)
    return if (w > 0 && h > 0) w * h else 0
}

internal fun InkBox.clearOfKeyboard(keyboard: InkBox, minWidth: Int, minHeight: Int): InkBox? {
    if (overlap(keyboard) == 0) return this
    return listOf(
        copy(bottom = keyboard.top), copy(top = keyboard.bottom),
        copy(right = keyboard.left), copy(left = keyboard.right)
    ).filter { it.width >= minWidth && it.height >= minHeight }.maxByOrNull { it.width * it.height }
}

// Keep geometry only. All coordinates stay on the phone.
internal class AnswerPlacement(screen: AgentScreen?, anchorId: Int?, evidence: List<InkBox> = emptyList()) {
    private data class Region(val box: InkBox, val weight: Int)
    private fun ControlTarget.box() = InkBox(left, top, right, bottom)
    private val cited = (listOfNotNull(anchorId?.let { screen?.item(it)?.target?.box() }) + evidence)
        .filter { it.width > 0 && it.height > 0 }.distinct()
    private val anchor = cited.singleOrNull()
    private val images = screen?.source?.targets.orEmpty()
        .filter { it.node.className == "android.widget.ImageView" }
        .map { it.box() }
    private val regions = screen?.source?.targets.orEmpty().mapNotNull { target ->
        val box = target.box()
        if (box.width <= 0 || box.height <= 0 || box == anchor) return@mapNotNull null
        val weight = when {
            target.selected || target.editor || target.editable -> 6
            target.clickable || target.longClickable || target.checkable || target.draggable -> 3
            target.scrollable -> return@mapNotNull null
            else -> 2
        }
        Region(box, weight)
    }
    private val inputsAndSelections = regions.filter { it.weight == 6 }.map { it.box }

    // Photo viewers often report the entire window as the picture, including letterboxing.
    private fun focus(area: InkBox): InkBox? {
        val photo = images.firstOrNull { it.overlap(area) >= 0.8 * area.width * area.height }
        if (photo == null || anchor != null && anchor != photo) return anchor
        return if (area.height > area.width) area.copy(top = area.top + area.height / 3, bottom = area.bottom - area.height / 3)
        else area.copy(left = area.left + area.width / 3, right = area.right - area.width / 3)
    }

    // Fit between several cited rows before allowing a scrollable answer to cover them.
    private inline fun largestFit(minimum: Int, maximum: Int, fallback: Int, fits: (Int) -> Boolean): Int {
        if (fits(maximum)) return maximum
        if (!fits(minimum)) return fallback
        var low = minimum
        var high = maximum
        while (high - low > 1) {
            val mid = (high + low) / 2
            if (fits(mid)) low = mid else high = mid
        }
        return low
    }

    fun maxWidth(area: InkBox, minimum: Int, minHeight: Int, gap: Int): Int {
        if (cited.size > 1) return largestFit(minimum, area.width, area.width) {
            inkPlacement(area, it, minHeight, null, cited, gap) != null
        }
        val row = focus(area) ?: return area.width
        if (row.top - area.top >= minHeight + gap || area.bottom - row.bottom >= minHeight + gap) return area.width
        val side = max(row.left - area.left, area.right - row.right) - gap
        return if (side in minimum..area.width) side else area.width
    }

    fun maxHeight(area: InkBox, width: Int, minimum: Int, gap: Int): Int {
        if (cited.size > 1) return largestFit(minimum, area.height, minimum) {
            inkPlacement(area, width, it, null, cited, gap) != null
        }
        val row = focus(area) ?: return area.height
        if (row.left - area.left >= width + gap || area.right - row.right >= width + gap) return area.height
        return (max(row.top - area.top, area.bottom - row.bottom) - gap).coerceIn(minimum, area.height)
    }

    fun coveredEvidence(area: InkBox, card: InkBox): Long =
        if (cited.size > 1) cited.sumOf { it.overlap(card).toLong() }
        else focus(area)?.overlap(card)?.toLong() ?: 0L

    fun coveredControls(card: InkBox): Double = regions.sumOf { (box, weight) ->
        weight.toDouble() * card.overlap(box) / (box.width.toDouble() * box.height)
    }

    fun place(area: InkBox, width: Int, height: Int, gap: Int): InkBox {
        val anchor = focus(area)
        val evidence = if (cited.size > 1) cited else listOfNotNull(anchor)
        if (evidence.isEmpty() && regions.isEmpty()) {
            // Keep the center and the app's bottom controls accessible without reading the screen.
            val margin = (area.height - height) / 3
            return area.fit(area.centerX - width / 2, area.bottom - height - margin, width, height)
        }
        val visible = anchor?.takeIf { area.overlap(it) == it.width * it.height }
        inkPlacement(area, width, height, visible, regions.map { it.box } + evidence, gap)?.let { return it }

        // On a dense screen prefer covering plain text over an input or selected control.
        val clear = inkPlacement(area, width, height, visible, inputsAndSelections + evidence, gap)
        val x = (anchor?.centerX ?: area.centerX) - width / 2
        val y = anchor?.bottom?.plus(gap) ?: (area.top + (area.height - height) * 3 / 5)
        var best = area.fit(x, y, width, height)
        var leastCovered = Long.MAX_VALUE
        var cost = Double.POSITIVE_INFINITY
        val size = width.toDouble() * height
        fun tryAt(left: Int, top: Int) {
            val card = area.fit(left, top, width, height)
            if (clear != null && inputsAndSelections.any { it.overlap(card) > 0 }) return
            val covered = evidence.sumOf { it.overlap(card).toLong() }
            if (covered > leastCovered) return
            var score = (abs(card.left - x) + abs(card.top - y)) * 0.04 / (area.width + area.height)
            for (region in regions) {
                if (covered == leastCovered && score >= cost) return
                val overlap = card.overlap(region.box)
                if (overlap > 0) {
                    val regionSize = region.box.width.toDouble() * region.box.height
                    score += region.weight * overlap.toDouble() / min(size, regionSize)
                }
            }
            if (covered < leastCovered || score < cost) {
                leastCovered = covered
                best = card
                cost = score
            }
        }

        if (clear != null) tryAt(clear.left, clear.top)
        else if (cited.size > 1) {
            inkPlacement(area, width, height, null, cited, gap)?.let { tryAt(it.left, it.top) }
        }
        if (anchor != null) {
            tryAt(x, y)
            tryAt(x, anchor.top - gap - height)
            tryAt(anchor.left - gap - width, anchor.centerY - height / 2)
            tryAt(anchor.right + gap, anchor.centerY - height / 2)
        }
        // Bound work even with a dense tree or a tablet-sized window.
        for (col in 0..6) for (row in 0..10) {
            tryAt(area.left + (area.width - width) * col / 6, area.top + (area.height - height) * row / 10)
        }
        return best
    }
}
