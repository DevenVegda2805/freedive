package dev.freedive

private const val MAX_GROUPS = 8
private const val GROUP_SIZE = 24

internal class ScreenGroup(val id: Int, val rows: List<AgentItem>, val rowIds: List<Int>) {
    val count get() = rows.size
    val labels: List<String> = rows.mapNotNull { row ->
        row.label.takeIf { !row.target.editor && it.length <= 48 && it == row.target.label }
    }.let { listOfNotNull(it.firstOrNull(), it.lastOrNull()).distinct() }
}

// The scanner walks the native tree in order. Split at the shallowest nearby branch.
internal fun AgentScreen.groups(): List<ScreenGroup> {
    val rows = allRows
    if (items.size != AGENT_MAX_ITEMS || rows.size !in (AGENT_MAX_ITEMS + 1)..(MAX_GROUPS * GROUP_SIZE) ||
        source.requiresPerson()) return emptyList()
    val ids = items.associate { it.target.node to it.id }
    val groups = mutableListOf<ScreenGroup>()
    var start = 0
    while (start < rows.size) {
        val limit = start + GROUP_SIZE
        val remaining = MAX_GROUPS - groups.size - 1
        val first = maxOf(start + 8, rows.size - GROUP_SIZE * remaining)
        val end = if (limit >= rows.size) rows.size else (limit downTo first).minBy { split ->
            val left = rows[split - 1].target.node.path + "."
            val right = rows[split].target.node.path + "."
            left.commonPrefixWith(right).count { it == '.' }
        }
        val branch = rows.subList(start, end)
        groups += ScreenGroup(groups.size + 1, branch, branch.mapNotNull { ids[it.target.node] })
        start = end
    }
    return groups
}

// Only the model's view changes. Keep the full tree for ambiguity and dispatch checks.
internal fun AgentScreen.inGroup(id: Int): AgentScreen? {
    val group = groups().singleOrNull { it.id == id } ?: return null
    val detail = group.rows.mapIndexed { index, row -> row.copy(id = index + 1) }
    return copy(items = detail, icons = emptyList(), group = id)
}
