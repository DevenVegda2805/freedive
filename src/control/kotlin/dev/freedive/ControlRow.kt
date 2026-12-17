package dev.freedive

private val ControlTarget.parentPath get() = node.path.substringBeforeLast('.', "")
private val durationCell = Regex("""[0-9]{1,2}:[0-5][0-9](?::[0-5][0-9])?""")

private val trackNumber = Regex("""[0-9]{2}""")

internal fun ControlScreen.hasPlaylistTrack(title: String): Boolean {
    val row = readRow(title) ?: return false
    // The Playlists fixture exposes a track index, title, and time as separate cells.
    return row.size == 3 && trackNumber.matches(row[0]) && row[1].equals(title, ignoreCase = true) &&
        durationCell.matches(row[2])
}

internal fun ControlScreen.rowAnswer(step: ControlStep.ReadRow): String? {
    val row = readRow(step.label) ?: return null
    if (!step.durationOnly) return row.joinToString(" · ")
    // Quote the visible time without interpreting units or choosing between competing values.
    return row.singleOrNull { !it.equals(step.label, ignoreCase = true) && durationCell.matches(it) }
}

private fun ControlTarget.readableCell() =
    available && !editor && !actionable && checked == null && caption == null &&
        node.className == "android.widget.TextView" && left < right && top < bottom &&
        controlLabel(label) == label

internal fun ControlScreen.readRow(label: String): List<String>? {
    val anchor = resolve(ControlStep.Point(label)) ?: return null
    val parent = anchor.parentPath
    if (parent.isEmpty() || !anchor.readableCell()) return null

    // Android may expose several rows as children of one list.
    val cells = targets.filter { it.parentPath == parent && it.top < anchor.bottom && it.bottom > anchor.top }
    if (cells.size < 2 || cells.any { !it.readableCell() }) return null
    val first = cells.first().node.path.substringAfterLast('.').toIntOrNull() ?: return null
    if (cells.indices.any { cells[it].node.path != "$parent.${first + it}" }) return null

    val band = cells.maxOf { it.top } until cells.minOf { it.bottom }
    if (cells.any { (it.top + it.bottom) / 2 !in band }) return null
    val row = cells.sortedBy { it.left }
    for ((previous, next) in row.zipWithNext()) {
        val gap = next.left - previous.right
        if (gap !in 0..maxOf(previous.bottom - previous.top, next.bottom - next.top)) return null
    }

    // Separate cells can form a private number when read together.
    val values = row.map { it.label }
    return values.takeIf { controlLabel(it.joinToString(" ")) != null }
}
