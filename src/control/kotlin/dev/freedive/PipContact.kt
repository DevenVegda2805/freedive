package dev.freedive

// Compare the first two branches below the shared parent. Ancestors are not competing siblings.
private fun ControlScreen.drawOrder(front: ControlTarget, back: ControlTarget): Int? {
    val a = front.node.path.split('.')
    val b = back.node.path.split('.')
    val branch = (0 until minOf(a.size, b.size)).firstOrNull { a[it] != b[it] } ?: return null
    fun order(path: List<String>) = drawingOrder[path.take(branch + 1).joinToString(".")] ?: 0
    val upper = order(a)
    val lower = order(b)
    return if (upper > 0 && lower > 0) upper.compareTo(lower) else 0
}

internal fun ControlScreen.above(front: ControlTarget, back: ControlTarget) = drawOrder(front, back) == 1

private fun ControlScreen.obstacles(target: ControlTarget) = targets.filter { other ->
    other != target && (other.actionable || other.editor || other.checkable) &&
        other.left < target.right && other.right > target.left &&
        other.top < target.bottom && other.bottom > target.top &&
        (drawOrder(other, target) ?: -1) >= 0
}

internal fun ControlScreen.coveringTarget(target: ControlTarget): ControlTarget? =
    obstacles(target).singleOrNull()?.takeIf {
        above(it, target) && it.left <= target.left && it.top <= target.top &&
            it.right >= target.right && it.bottom >= target.bottom
    }

// Preview the exposed bounds. Android still gets the original, freshly verified node.
internal fun ControlScreen.tapContact(target: ControlTarget, minimum: Int): ControlTarget? {
    val covers = obstacles(target)
    if (covers.isEmpty()) return target
    val x = (target.left + target.right - minimum) / 2
    val y = (target.top + target.bottom - minimum) / 2
    if (covers.none { it.right > x && it.left < x + minimum && it.bottom > y && it.top < y + minimum })
        return target
    if (target.visualOnly || !target.available || target.unsafeAction() ||
        masks.any { it.overlaps(target.left, target.top, target.right, target.bottom) } ||
        covers.any { !above(it, target) || !it.available || it.editor || it.unsafeAction() }) return null

    // Find the largest clear square near the center, including gaps between multiple raised controls.
    fun ControlTarget.box() = InkBox(left, top, right, bottom)
    val frame = target.box()
    val occupied = covers.map { it.box() }
    var low = minimum
    var high = minOf(frame.width, frame.height)
    var contact: InkBox? = null
    while (low <= high) {
        val size = low + (high - low) / 2
        val area = inkPlacement(frame, size, size, null, occupied, 0)
        if (area == null) {
            high = size - 1
        } else {
            contact = area
            low = size + 1
        }
    }
    return contact?.let { target.copy(left = it.left, top = it.top, right = it.right, bottom = it.bottom) }
}
