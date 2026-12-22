package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckedOptionTest {
    private val option = CheckedOption("Snap to grid", true)
    private val off = ControlTarget("Snap to grid", ControlNode("0.3", 4, "android.widget.Switch", "toggle", null),
        12, 320, 720, 410, clickable = true, checked = false)
    private val on = off.copy(checked = true)
    private fun page(vararg rows: ControlTarget, window: Int = 9) =
        ControlScreen("dev.example", window, rows.toList()).forAgent("Sketch")

    private fun proposed(label: String = option.label, enabled: Boolean = true) =
        AgentObjective("Update one switch", listOf(Requirement("Use the requested value",
            if (enabled) EvidenceKind.CHECKED else EvidenceKind.UNCHECKED, label, "verified")))

    @Test fun aModelCheckCannotSubstituteANameDirectionOrPermission() {
        for (goal in listOf("Tell me about Snap to grid", "Describe Snap to grid",
            "Find photos", "Snap to grid tomorrow", "Where is Snap to grid?", "Enable Guides",
            "Disable Snap to grid", "Enable Guides and choose Snap to grid", "Por favor, Snap to grid",
            "Snap to grid", "Underline March then activate Snap to grid")) {
            val progress = AgentProgress(goal)
            assertFalse(goal, progress.acceptObjective(proposed()))
            assertNull(progress.objective.snapshot)
        }
        val unsafe = AgentProgress("Zahlungen Payments")
        assertFalse(unsafe.acceptObjective(proposed("Payments")))
    }

    @Test fun anUnfamiliarOptionNeedsAnActualCheckedReceiptOnTheOriginalSwitch() {
        val task = AgentProgress("Activa Snap to grid por favor")
        assertTrue(task.acceptObjective(proposed()))
        assertEquals(option, task.requestedOption)
        task.observe(page(on))
        assertFalse(task.allObserved)
        assertFalse(task.canTap(page(on), on))
        assertTrue(task.canTap(page(off), off))
        assertFalse(task.canTap(page(off, off.copy(label = "Shadows")), off.copy(label = "Shadows")))
        task.confirmed(option, page(on))
        assertTrue(task.allObserved)
        assertFalse(task.objective.satisfiedOn(page(on, window = 71)))
        assertFalse(task.objective.satisfiedOn(page(on.copy(node = on.node.copy(source = 44)))))
        assertFalse(task.objective.satisfiedOn(page(off)))
    }

    @Test fun aPlanCanAddARequirementForASwitchInsideAnExplicitlyRequestedApp() {
        val task = AgentProgress("Open Sketch then enable Snap to grid")
        assertTrue(task.acceptObjective(proposed()))
        assertNull(task.requestedOption)
        assertFalse(task.canTap(page(off), off))
        task.arrived(AgentAction.Open("Sketch"), "Sketch", page(off))
        assertEquals(option, task.requestedOption)
        task.confirmed(option, page(on))
        assertTrue(task.allObserved)
    }

    @Test fun aLaterCheckDoesNotRerequestAnAlreadyVerifiedSetting() {
        val task = AgentProgress("Open Sketch then enable Snap to grid then point to Canvas")
        val initial = proposed()
        assertTrue(task.acceptObjective(initial))
        task.arrived(AgentAction.Open("Sketch"), "Sketch", page(off))
        task.confirmed(option, page(on))
        assertEquals("verified", task.objective.snapshot?.requirements?.single()?.status)
        val next = initial.copy(requirements = initial.requirements + Requirement("Find canvas", null, null))
        assertTrue(task.acceptObjective(next))
        assertFalse(task.allObserved)
        assertNull(task.requestedOption)
        assertFalse(task.acceptObjective(proposed(enabled = false)))
    }

    @Test fun aModelCannotInvertAUserSuppliedBoolean() {
        for (goal in listOf("Leave Snap to grid off", "Snap to grid: off", "Keep Snap to grid OFF")) {
            val progress = AgentProgress(goal)
            assertFalse(goal, progress.acceptObjective(proposed()))
        }
    }

    @Test fun aRequestedValueIsIndependentOfWordOrder() {
        for (goal in listOf("Please enable Snap to grid", "Turn on the Snap to grid", "Turn Snap to grid on",
            "Could you switch Snap to grid on?")) assertEquals(goal, option, AgentProgress(goal).requestedOption)
        assertEquals(option.copy(enabled = false), "Disable Snap to grid".requestedOption())
        assertEquals(CheckedOption("自动换行", false), "请禁用自动换行".requestedOption())
        assertNull("Should I enable Snap to grid?".requestedOption())
        assertNull("Switch to Snap to grid".requestedOption())
        for (label in listOf("Payments", "Auto pay", "Billing", "Transfers", "Purchases", "Permissions")) {
            assertNull(label, "Enable $label".requestedOption())
            val control = off.copy(label = label)
            assertEquals(Decision.MANUAL, page(control).items.single().tapDecision("Enable $label"))
        }
    }

    @Test fun onlyOneNativeSwitchCanBeChangedOrVerified() {
        val original = page(off)
        val task = AgentProgress("Enable Snap to grid")
        assertEquals(off, option.target(original))
        assertTrue(task.canTap(original, off))
        assertFalse(task.canTap(page(on), on))
        assertFalse(task.canFinish(original, "Snap to grid"))
        assertTrue(option.confirmed(original, page(on), off))
        assertTrue(option.confirmed(page(on), page(on), on))
        assertFalse(option.confirmed(original, page(on, off), off))
        assertFalse(option.confirmed(original, page(on, window = 3), off))
        assertFalse(option.confirmed(original, page(on.copy(bottom = 420)), off))
        assertFalse(option.confirmed(original, page(on.copy(node = on.node.copy(path = "0.4"))), off))
        assertFalse(option.confirmed(original, page(off, on.copy(label = "Auto save")), off))
        assertNull(option.target(page(on.copy(node = on.node.copy(className = "android.widget.RadioButton")))))
        assertNull(option.target(page(on.copy(available = false))))
        assertNull(option.target(page(on.copy(node = on.node.copy(viewId = "delete_account")))))
    }

    @Test fun aToggleDoesNotDischargeTheNextRequirement() {
        val task = AgentProgress("Enable Snap to grid then open Sketch")
        assertEquals(option, task.requestedOption)
        task.confirmed(option, page(on))
        assertFalse(task.allObserved)
        assertNull(task.requestedOption)
        assertTrue(task.requestsVisit("Sketch"))
    }
}
