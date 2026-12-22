package dev.freedive

// Local window identity. Only normalized image coordinates leave the phone.
internal data class WindowBounds(
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val rotation: Int, val transitionAt: Long
) {
    private val width = right.toLong() - left
    private val height = bottom.toLong() - top
    val valid get() = width in 1..Int.MAX_VALUE.toLong() && height in 1..Int.MAX_VALUE.toLong() && rotation in 0..3

    fun matches(w: Int, h: Int) = valid && width == w.toLong() && height == h.toLong()

    fun box(row: AgentItem): List<Int>? {
        val target = row.target
        if (!target.visualOnly || center(row) == null) return null
        fun x(pixel: Int) = (((pixel.toLong() - left) * 1000 + width / 2) / width).toInt()
        fun y(pixel: Int) = (((pixel.toLong() - top) * 1000 + height / 2) / height).toInt()
        return listOf(row.id, x(target.left), y(target.top), x(target.right), y(target.bottom))
    }

    fun center(row: AgentItem): List<Int>? {
        val target = row.target
        if (!valid || !target.available || target.editor || target.left >= target.right || target.top >= target.bottom ||
            target.left < left || target.top < top || target.right > right || target.bottom > bottom) return null
        // Both axes use screen pixels before resizing. Preserve half-pixel centers until rounding.
        fun normalized(start: Int, end: Int, origin: Int, span: Long) =
            (((start.toLong() + end - 2L * origin) * 500 + span / 2) / span).toInt()
        return listOf(row.id, normalized(target.left, target.right, left, width),
            normalized(target.top, target.bottom, top, height))
    }
}

internal fun AgentScreen.imageCenters(): List<List<Int>> {
    val bounds = source.windowBounds ?: return emptyList()
    if (!source.visionSafe || source.requiresPerson()) return emptyList()
    return items.mapNotNull(bounds::center)
}
