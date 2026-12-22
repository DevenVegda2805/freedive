package dev.freedive

// A model can anticipate taps on one panel. Each one still goes through the normal dispatcher.
internal class PipSequence private constructor(
    private val origin: SelectionSource,
    private val keyboard: Boolean,
    private val panel: List<ControlTarget>,
    private val pending: List<Int>,
    private val watch: List<Int>
) {
    fun next(view: PipView, effect: PipEffect?, change: List<Int>?): PipProposal? {
        val rows = view.rows
        if (effect == null || !effect.stablePanel() || origin != rows.source || keyboard != view.keyboard ||
            !rows.screen.stillMatches(effect.after) || effect.pixels != null && change == null ||
            pending.indices.any { rows.targets[pending[it]] != panel[it + 1] }) {
            PipTiming.mark("sequence_discarded")
            return null
        }
        val nextWatch = if (watch.size == 1) {
            val id = effect.readout?.let(rows::id) ?: return null
            listOf(id)
        } else watch
        PipTiming.mark("sequence_continued")
        return PipProposal(PipTool.Touch(pending.first(), false), PipMode.ACT, emptyList(), pending.drop(1),
            watch = nextWatch)
    }

    companion object {
        fun prepare(proposal: PipProposal, view: PipView, goal: String, mode: PipMode?): PipSequence? {
            val pending = proposal.remainingTaps
            if (pending.isEmpty()) return null
            val first = proposal.tool as PipTool.Touch
            val rows = view.rows
            if (mode != PipMode.ACT) throw PipRetry("Read mode requires one navigation step at a time.")
            val refs = listOf(first.ref) + pending
            if (refs.distinct().size < refs.size && proposal.watch.isEmpty()) {
                throw PipRetry("No tap was sent. Repeated keys need a watch on the changing readout. " +
                    "Cite its row id or a short rectangle in the current image, or use one tap at a time.")
            }
            val panel = refs.map {
                val control = rows.bind(PipTool.Touch(it, false), goal, mode, view.frame != null).target
                if (control.visualOnly || control.checkable || control.hasDetails || control.listRow != null ||
                    control.node.navigationRole() || control.scrollable || control.mayChangeState()) {
                    throw PipRetry("Use a single tap. Only an unchanged group of simple visible controls can be queued.")
                }
                control
            }
            return PipSequence(rows.source, view.keyboard, panel, pending, proposal.watch)
        }
    }
}
