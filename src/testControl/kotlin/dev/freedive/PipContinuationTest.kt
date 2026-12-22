package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PipContinuationTest {
    private val goal = "Poursuis la recherche jusqu'à trouver le festival"
    private val button = ControlTarget("Plus loin", ControlNode("0.0", 1, "android.widget.Button", null, null),
        0, 100, 300, 160, clickable = true)
    private val status = ControlTarget("Aucun à 5 km", ControlNode("0.1", 2, "android.widget.TextView", null, null),
        0, 160, 300, 210)
    private val initial = ControlScreen("example", 1, listOf(button, status))
    private val refs = PipReferences()
    private val progress = PipProgress(goal)

    private fun rows(screen: ControlScreen) = refs.bind(screen.forAgent("Atlas"), false, false, null)

    @Test fun onlyProvenFullCoverageRetiresAReferenceUntilTheNextObservation() {
        val original = requireNotNull(rows(initial).id(button))
        val popup = button.copy(label = "Details", node = button.node.copy(path = "0.2", source = 3))
        val overlay = initial.copy(targets = initial.targets + popup)
        assertEquals(original, rows(overlay).id(button))
        val ordered = overlay.copy(drawingOrder = mapOf("0.0" to 1, "0.2" to 2))
        val partial = ordered.copy(targets = initial.targets + popup.copy(left = 120))
        assertEquals(original, rows(partial).id(button))

        val covered = rows(ordered)
        assertThrows(PipRetry::class.java) { covered.target(original) }
        assertThrows(PipRetry::class.java) { covered.note(listOf(original)) }
        val foreground = covered.rows(PipMode.ACT).getJSONArray(1)
        assertEquals(covered.id(popup), foreground.getInt(0))
        assertEquals("tap coversControls", foreground.getString(3))
        assertFalse(covered.rows(PipMode.ACT).toString().contains(button.label))
        assertFalse(covered.note(listOf(foreground.getInt(0))).json().toString().contains("coversControls"))

        val restored = rows(initial)
        assertThrows(PipRetry::class.java) { restored.target(original) }
        assertEquals(button, restored.target(requireNotNull(restored.id(button))))
        assertEquals("tap", restored.rows(PipMode.ACT).getJSONArray(0).getString(3))
    }

    private fun advance(before: ControlScreen, after: ControlScreen): PipEffect {
        val rows = rows(before)
        val tap = PipTool.Touch(requireNotNull(rows.id(before.targets.first())), false)
        val target = rows.bind(tap, goal, PipMode.ACT, false).target
        progress.reconcile(before, false)
        assertTrue(progress.accept(PipProposal(tap, PipMode.ACT, emptyList()), PipView(rows, null, false)))
        progress.checkDispatch(tap, before, target)
        progress.dispatched(tap, before, target)
        return PipEffect(tap, before, target, after, shown = rows.targets.values).also { progress.record(target.label, it) }
    }

    @Test fun aNewScopeAllowsAnotherDecisionButDoesNotProveSuccess() {
        var page = initial
        for (radius in listOf(10, 20, 40)) {
            val reading = status.copy(label = "Aucun à $radius km")
            val next = initial.copy(targets = listOf(button, reading))
            val effect = advance(page, next)
            assertFalse(effect.uncertain)
            assertEquals(page.targets.last().label, effect.previousReadout)
            assertEquals(reading, effect.refreshed)
            val current = rows(next)
            val proof = listOf(requireNotNull(current.id(reading)))
            assertTrue(effect.evidence(current).isEmpty())
            assertFalse(progress.supports(PipTool.Finish("Trouvé", false, proof, emptyList()), current, false))
            page = next
        }
        assertTrue(advance(page, page).uncertain)
    }

    @Test fun aCycleStopsEvenWhenAndroidRebuildsBothRows() {
        fun page(value: ControlTarget, id: Int) = initial.copy(targets = listOf(
            button.copy(node = button.node.copy(source = id)),
            value.copy(node = status.node.copy(source = id + 1))
        ))
        val further = page(status.copy(label = "Aucun à 10 km"), 3)
        val reset = page(status, 5)
        assertFalse(advance(initial, further).uncertain)
        assertFalse(advance(further, reset).uncertain)
        assertThrows(PipRetry::class.java) { advance(reset, further) }
    }

    @Test fun anUnrelatedChangeOrUnsafeButtonCannotEnableAnotherPress() {
        val distant = status.copy(top = 720, bottom = 780)
        val unrelated = status.copy(node = status.node.copy(path = "0.4.0"))
        val nested = button.copy(node = button.node.copy(path = "0.3.0"))
        for ((action, value) in listOf(
            button to distant, nested to unrelated, button to status.copy(clickable = true),
            button.copy(label = "Save") to status, button.copy(label = "Delete") to status,
            button.copy(checked = false) to status
        )) {
            val before = initial.copy(targets = listOf(action, value))
            val after = before.copy(targets = listOf(action, value.copy(label = "Another status")))
            val effect = PipEffect(PipTool.Touch(1, false), before, action, after, shown = before.targets)
            assertTrue(action.label, effect.uncertain)
        }
    }

    @Test fun neitherAnOmittedStatusNorLoadingCanBecomeAContinuation() {
        val tap = PipTool.Touch(1, false)
        val next = initial.copy(targets = listOf(button, status.copy(label = "Aucun à 10 km")))
        val loading = initial.copy(targets = listOf(button, status.copy(label = "Loading")))
        assertTrue(PipEffect(tap, initial, button, next, shown = listOf(button)).uncertain)
        assertTrue(PipEffect(tap, initial, button, loading, shown = initial.targets).uncertain)
    }

    @Test fun oneChangeCannotAuthorizeASequenceOrATapAfterAnotherUpdate() {
        val next = initial.copy(targets = listOf(button, status.copy(label = "Aucun à 10 km")))
        advance(initial, next)
        val current = rows(next)
        val id = requireNotNull(current.id(button))
        val tap = PipTool.Touch(id, false)
        val proposal = PipProposal(tap, PipMode.ACT, emptyList(), remainingTaps = listOf(id))
        assertThrows(PipRetry::class.java) { progress.accept(proposal, PipView(current, null, false)) }
        val drift = initial.copy(targets = listOf(button, status.copy(label = "Aucun à 15 km")))
        assertThrows(PipRetry::class.java) { progress.checkDispatch(tap, drift, button) }
    }

    @Test fun evenDistinctValuesCannotExcuseAnEndlessLoop() {
        var page = initial
        for (index in 1..6) {
            val next = initial.copy(targets = listOf(button, status.copy(label = "Zone $index")))
            assertFalse(advance(page, next).uncertain)
            page = next
        }
        assertThrows(PipRetry::class.java) { advance(page, initial) }
    }
}
