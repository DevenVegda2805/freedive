package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectiveTrackerTest {
    private val selected = ControlTarget("Arches", ControlNode("0.1", 1, "View", null, null),
        5, 10, 600, 720, clickable = true, selected = true)
    private fun screen(vararg rows: ControlTarget) = ControlScreen("dev.example", 4, rows.toList()).forAgent("Atlas")
    private fun plan(vararg requirements: Requirement) = AgentObjective("Inspect gallery", requirements.toList())

    @Test fun aModelChecklistCannotReduceLaunchReview() {
        for (check in listOf(EvidenceKind.SELECTED, EvidenceKind.TRANSITION, EvidenceKind.VISIBLE)) {
            val progress = AgentProgress("The Atlas icon is blue")
            assertEquals(Decision.REVIEW, progress.openDecision("Atlas"))
            assertTrue(progress.acceptObjective(plan(Requirement("Go", check, "Arches"))))
            assertEquals(Decision.REVIEW, progress.openDecision("Atlas"))
            progress.requireEvidence()
            assertEquals(Decision.REVIEW, progress.openDecision("Atlas"))
        }
    }

    @Test fun requirementsStartUnverifiedAndAReplacementCannotDiscardThem() {
        val tracker = ObjectiveTracker()
        val request = plan(Requirement("Open gallery", EvidenceKind.APP, "Gallery", "verified"),
            Requirement("Find arches", null, null, "verified"))
        assertTrue(tracker.accept(request))
        assertFalse(tracker.complete)
        tracker.verified(EvidenceKind.APP, "Other")
        assertFalse(tracker.complete)
        tracker.verified(EvidenceKind.APP, "Gallery")
        assertFalse(tracker.accept(plan(request.requirements.first())))
        assertFalse(tracker.accept(request.copy(title = "New objective")))
        assertFalse(tracker.accept(plan(Requirement("Open gallery", EvidenceKind.VISIBLE, "Gallery"),
            request.requirements.last())))
        assertFalse(tracker.complete)
        val refine = Requirement("Find arches", EvidenceKind.SELECTED, "Arches", "verified")
        assertTrue(tracker.accept(plan(request.requirements.first(), refine)))
        assertFalse(tracker.complete)
        tracker.observe(screen(selected))
        assertTrue(tracker.complete)
        assertTrue(tracker.accept(plan(request.requirements.first(), refine)))
        assertTrue(tracker.complete)
    }

    @Test fun confirmingASelectionCannotEraseAnUnrelatedInstruction() {
        val page = screen(selected)
        for (outline in listOf(false, true)) {
            val task = AgentProgress("Alphabetize these Arches")
            if (outline) assertTrue(task.acceptObjective(plan(Requirement("Group", EvidenceKind.SELECTED, "Arches"))))
            task.requireEvidence()
            task.observe(page)
            assertFalse(task.allObserved)
            task.selected("Arches")
            assertFalse(task.canFinish(page, "Arches"))
        }
    }

    @Test fun aVerifiedSearchOnlyConsumesAReceiptWhenThereIsAMatchingCheck() {
        val tracker = ObjectiveTracker()
        val missing = Requirement("Lookup", null, null)
        val known = missing.copy(check = EvidenceKind.RESULTS, value = "tulips")
        val request = PendingSearch("dev.example", "tulips")
        assertTrue(tracker.accept(plan(missing)))
        tracker.verifiedSearch(EvidenceKind.RESULTS, request)
        assertTrue(tracker.accept(plan(known)))
        assertFalse(tracker.complete)
        tracker.verifiedSearch(EvidenceKind.RESULTS, request)
        assertTrue(tracker.complete)
        assertTrue(tracker.accept(plan(known, known.copy(goal = "Again"))))
        tracker.verifiedSearch(EvidenceKind.RESULTS, request.copy())
        assertFalse(tracker.complete)
        tracker.verifiedSearch(EvidenceKind.RESULTS, PendingSearch("dev.example", "tulips"))
        assertTrue(tracker.complete)
    }

    @Test fun anAppReceiptDoesNotRequireOpeningUpTheScreenToThePlanner() {
        val launch = AgentAction.Open("Atlas", launchOnly = true)
        val task = AgentProgress("Open Atlas")
        val arrive = Requirement("Visit", EvidenceKind.APP, "Atlas")
        assertTrue(task.acceptObjective(plan(arrive)))
        assertTrue(task.checkedLaunch(launch).launchOnly)
        val compound = AgentProgress("Open Atlas and read the weather")
        assertTrue(compound.acceptObjective(plan(arrive)))
        assertFalse(compound.checkedLaunch(launch).launchOnly)
    }

    @Test fun aFreshObservationCanRevokeSelectionAndVisibility() {
        val tracker = ObjectiveTracker()
        assertTrue(tracker.accept(plan(Requirement("Find arches", EvidenceKind.VISIBLE, "Arches"),
            Requirement("Select", EvidenceKind.SELECTED, "Arches"))))
        tracker.observe(screen(selected))
        assertTrue(tracker.complete)
        tracker.observe(screen(selected.copy(selected = false)))
        assertFalse(tracker.complete)
        tracker.observe(screen(selected, selected.copy(node = selected.node.copy(path = "0.2"))))
        assertFalse(tracker.complete)
        tracker.observe(screen(selected))
        assertTrue(tracker.complete)
        tracker.observe(screen(selected.copy(label = "Not a robot")))
        assertFalse(tracker.complete)
        tracker.blocked()
        assertTrue(tracker.snapshot!!.requirements.all { it.status == "blocked" })
    }

    @Test fun twoRequestedTabsCanBeVisitedWithoutRequiringBothToStaySelected() {
        val next = selected.copy(label = "Delta", node = selected.node.copy(path = "0.2", source = 2))
        val outline = plan(Requirement("Visit", EvidenceKind.VISITED, "Arches"),
            Requirement("Finish", EvidenceKind.SELECTED, "Delta"))
        fun task() = AgentProgress("Select Arches then select Delta").also {
            assertTrue(it.acceptObjective(outline))
        }
        val ordered = task()
        ordered.observe(screen(selected))
        assertFalse(ordered.objective.complete)
        ordered.observe(screen(next))
        assertTrue(ordered.objective.complete)
        assertTrue(ordered.canFinish(screen(next), "Delta"))
        assertFalse(ordered.objective.satisfiedOn(screen(selected)))
        val missing = task()
        missing.observe(screen(selected.copy(selected = false), next))
        assertFalse(missing.objective.complete)
        assertFalse(missing.canFinish(screen(next), "Delta"))
        val absent = AgentProgress("Select Delta")
        assertTrue(absent.acceptObjective(outline))
        absent.observe(screen(selected))
        absent.observe(screen(next))
        assertFalse(absent.objective.complete)
    }

    @Test fun repeatedLabelsRequireDistinctVerifiedOperations() {
        val tracker = ObjectiveTracker()
        tracker.accept(plan(Requirement("Start left", EvidenceKind.TRANSITION, "Start"),
            Requirement("Start right", EvidenceKind.TRANSITION, "Start")))
        tracker.verified(EvidenceKind.TRANSITION, "Start")
        assertFalse(tracker.complete)
        assertEquals(1, tracker.snapshot!!.requirements.count { it.status == "verified" })
        tracker.verified(EvidenceKind.TRANSITION, "Start")
        assertTrue(tracker.complete)
    }

    @Test fun aNewlyDiscoveredRequirementCanOnlyExtendThePlan() {
        val tracker = ObjectiveTracker()
        val launch = Requirement("Visit", EvidenceKind.APP, "Atlas")
        val locate = Requirement("Locate", null, null)
        assertTrue(tracker.accept(plan(launch, locate)))
        tracker.verified(EvidenceKind.APP, "Atlas")
        tracker.blocked()
        val choose = locate.copy(check = EvidenceKind.SELECTED, value = "Arches")
        val read = Requirement("Look for a caption", EvidenceKind.VISIBLE, "Sky", "verified")
        assertFalse(tracker.accept(plan(choose, launch, read)))
        assertTrue(tracker.accept(plan(launch, choose, read)))
        tracker.observe(screen(selected))
        assertEquals(listOf("verified", "verified", "pending"), tracker.snapshot!!.requirements.map { it.status })
        assertFalse(tracker.complete)
        assertFalse(tracker.accept(plan(launch, choose)))
        tracker.observe(screen(selected, selected.copy(label = "Sky", selected = false, clickable = false,
            node = selected.node.copy(path = "0.2", source = 2))))
        assertTrue(tracker.complete)
    }

    @Test fun aSecondSelectionWithTheSameNameCannotBeMergedIntoEvidence() {
        val progress = AgentProgress("Select Arches")
        val copy = selected.copy(node = selected.node.copy(path = "0.80", source = 80))
        val duplicate = screen(selected, copy)
        progress.observe(duplicate)
        assertFalse(progress.allObserved)
        progress.observe(screen(selected))
        assertTrue(progress.allObserved)
        assertFalse(progress.holdsSelection(duplicate))
    }

    @Test fun aModelPlanCannotDropUnrecognizedWorkOrChangeAuthorization() {
        for (goal in listOf("Underline March then open Atlas", "Open Atlas then underline March")) {
            val task = AgentProgress(goal)
            val open = AgentAction.Open("Atlas", launchOnly = true)
            assertFalse(goal, task.checkedLaunch(open).launchOnly)
            task.objective.accept(plan(Requirement("Visit Atlas", EvidenceKind.APP, "Atlas")))
            task.arrived(open, "Atlas", screen(selected))
            assertTrue(task.objective.complete)
            assertFalse(goal, task.allObserved)
            assertFalse(goal, task.canFinish(screen(selected), "Arches"))
        }
        val edit = AgentProgress("Underline Arches")
        edit.objective.accept(plan(Requirement("Find Arches", EvidenceKind.VISIBLE, "Arches")))
        edit.observe(screen(selected))
        assertFalse(edit.canPointAt(screen(selected), selected))
        assertFalse(edit.canFinish(screen(selected), "Arches"))
        assertFalse(edit.canAnswer("I underlined Arches.", true))
    }
}
