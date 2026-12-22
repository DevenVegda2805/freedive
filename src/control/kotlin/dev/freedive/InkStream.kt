package dev.freedive

// Only complete rows may reach Pip's paper. The final action still needs a full parse.
internal class InkStream(
    private val invalid: () -> Unit = {},
    pip: Boolean = false,
    private val emit: (List<InkStroke>) -> Unit
) {
    private val drawing = InkDrawing.Builder()
    private val pending = StringBuilder()
    private var prefix = if (pip) ANNOTATE else FIRST
    private var remaining = AGENT_REPLY_LIMIT
    private var separators = if (pip) -1 else 0

    fun feed(delta: String) {
        var rows: MutableList<InkStroke>? = null
        for (c in delta) {
            if (remaining == 0) break
            remaining--
            if (c != ']') {
                pending.append(c)
                if (c == ',' && invalidPrefix(++separators)) {
                    remaining = 0
                    invalid()
                    break
                }
                continue
            }
            val start = prefix.find(pending)?.range?.last
            val stroke = start?.let { values(it + 1)?.let(drawing::add) }
            pending.setLength(0)
            // An outer closing bracket or a malformed row ends the preview stream.
            if (stroke == null) {
                remaining = 0
                if (start != null) invalid()
                break
            }
            prefix = NEXT
            separators = -1 // The next comma separates rows.
            if (rows == null) rows = mutableListOf()
            rows.add(stroke)
        }
        // One UI update even when a provider sends the whole page at once.
        rows?.let(emit)
    }

    private fun invalidPrefix(count: Int): Boolean {
        if (count != InkDrawing.START_VALUES && count != InkDrawing.MAX_ROW) return false
        val start = prefix.find(pending)?.range?.last ?: return false
        if (count == InkDrawing.MAX_ROW) return true
        val row = values(start + 1, pending.length - 1) ?: return true
        return InkDrawing.stalled(row)
    }

    private fun values(start: Int, end: Int = pending.length): List<Int>? {
        val values = pending.substring(start, end).split(',', limit = InkDrawing.MAX_ROW + 1)
        if (values.size > InkDrawing.MAX_ROW) return null
        return values.map {
            val token = it.trim(' ', '\t', '\r', '\n')
            if (!INTEGER.matches(token)) return null
            token.toInt()
        }
    }

    private companion object {
        const val WS = """[ \t\r\n]*"""
        val FIRST = Regex("""^$WS\{$WS"draw"$WS:$WS\[$WS\[""")
        val ANNOTATE = Regex("""^$WS\{$WS"tool"$WS:$WS"annotate"$WS,$WS"draw"$WS:$WS\[$WS\[""")
        val NEXT = Regex("""^$WS,$WS\[""")
        val INTEGER = Regex("""0|[1-9][0-9]{0,2}""")
    }
}
