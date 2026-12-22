package dev.freedive

// Only edits read back by Android in this task may become evidence. Never project their values.
internal class PipForm {
    private val entries = linkedMapOf<ControlNode, VerifiedEntry>()
    private var source: SelectionSource? = null

    private fun here(screen: ControlScreen) = source == SelectionSource(screen.windowId, screen.packageName)

    fun visible(screen: ControlScreen): Set<ControlNode> {
        if (!here(screen)) return emptySet()
        return entries.filterValues { entry ->
            val field = screen.targets.singleOrNull { it.node == entry.target.node } ?: return@filterValues false
            if (!field.editor || field.editable || !field.available || field.editorValue != EditorValue(entry.text) ||
                field.label != entry.target.label && !(field.label.isEmpty() && entry.target.descriptionOnly))
                throw PipStop(R.string.pip_edit)
            true
        }.keys
    }

    fun exact(screen: ControlScreen) = entries.isEmpty() || visible(screen).size == entries.size

    fun values(screen: ControlScreen) = visible(screen).map { entries.getValue(it).text }

    fun observe(effect: PipEffect) {
        val screen = effect.after
        if (entries.isNotEmpty() && !exact(screen)) {
            if (effect.entered || effect.movedKeyboard) throw PipStop(R.string.pip_edit)
            entries.clear()
            source = null
        }
        val edit = effect.action as? PipTool.Type ?: return
        val target = effect.subject ?: return
        if (!effect.entered || target.isSearchControl() || screen.searchField?.node == target.node) return
        source = SelectionSource(screen.windowId, screen.packageName)
        entries[target.node] = VerifiedEntry(target, edit.text)
        if (!exact(screen)) throw PipStop(R.string.pip_edit)
    }
}
