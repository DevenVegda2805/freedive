package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenGroupTest {
    private fun rows(count: Int = 80, perBranch: Int = 20) = List(count) { i ->
        val node = ControlNode("0.${i / perBranch}.${i % perBranch}", i, "View", null, null)
        ControlTarget("Section ${i / perBranch} row ${i % perBranch}", node, 0, i * 5, 150, i * 5 + 5, clickable = true)
    }

    private fun page(rows: List<ControlTarget>) = ControlScreen("sample", 11, rows).forAgent("Reader")

    @Test fun aCrowdedScreenCanRevealTheRestOfOneNativeBranch() {
        val rows = rows()
        val page = page(rows)
        assertFalse(page.items.any { it.target == rows.last() })
        val groups = page.groups()
        assertEquals(listOf(20, 20, 20, 20), groups.map { it.count })
        assertTrue(rows.last().label in groups.last().labels)
        val detail = checkNotNull(page.inGroup(groups.last().id))
        assertEquals(rows.takeLast(20), detail.items.map { it.target })
        assertEquals(rows.last(), detail.item(20)?.target)
        assertEquals(page.source, detail.source)
        assertEquals(page.allRows, detail.allRows)
        assertTrue(detail.groups().isEmpty())
        assertNull(detail.inGroup(1))
        assertNull(page.inGroup(0))
        assertNull(page.inGroup(5))
    }

    @Test fun drillingDownNeverTurnsAnAmbiguousNameIntoAPermission() {
        val rows = rows().toMutableList()
        rows[0] = rows.first().copy(label = rows.last().label)
        val page = page(rows)
        val detail = checkNotNull(page.inGroup(page.groups().last().id))
        assertFalse(detail.matchesRequestedControl(rows.last().label, rows.last()))
        assertNull(detail.source.resolve(ControlStep.Tap(rows.last().label)))
    }

    @Test fun aResizePreservesTheNativeBindingOfEveryLocalId() {
        val page = page(rows())
        val detail = checkNotNull(page.inGroup(3))
        val resized = page.source.copy(targets = page.source.targets.map { it.copy(bottom = it.bottom + 1) })
        val row = checkNotNull(detail.item(1))
        val moved = checkNotNull(detail.afterLayout(resized, row))
        assertEquals(detail.group, moved.group)
        assertEquals(row.target.node, moved.item(1)?.target?.node)
        assertFalse(page.item(1)?.target?.node == row.target.node)
        val reordered = resized.copy(targets = resized.targets.reversed())
        assertNull(detail.afterLayout(reordered, row))
    }

    @Test fun changingTheRowNumberCannotRepeatATapInAGroup() {
        val overview = page(rows())
        val detail = checkNotNull(overview.inGroup(4))
        assertEquals(overview.item(61)?.target, detail.item(1)?.target)
        val journal = AgentJournal()
        assertTrue(journal.begin(overview, AgentAction.Tap(61)))
        assertFalse(journal.begin(detail, AgentAction.Tap(1)))
    }

    @Test fun reusingARowNumberInAGroupDoesNotBlockADifferentTarget() {
        val overview = page(rows())
        val detail = checkNotNull(overview.inGroup(4))
        assertTrue(overview.item(1)?.target != detail.item(1)?.target)
        val journal = AgentJournal()
        assertTrue(journal.begin(overview, AgentAction.Tap(1)))
        assertTrue(journal.begin(detail, AgentAction.Tap(1)))
    }

    private fun groupedTap(overview: AgentScreen) = PendingOutcome(
        checkNotNull(overview.inGroup(4)), AgentAction.Tap(1), AgentProgress("Tap Section 3 row 0"), tapped = true
    )

    @Test fun returningToTheOverviewDoesNotVerifyATap() {
        val overview = page(rows())
        assertEquals(PendingOutcome.Unchanged, groupedTap(overview).assess(overview, SETTLE_MS))
    }

    @Test fun aGroupedTapReportsOnlyTheActualChange() {
        val rows = rows()
        val after = rows.mapIndexed { index, row -> if (index == 60) row.copy(label = "Details") else row }
        val updated = page(after)
        assertEquals(PendingOutcome.Updated(updated, "Details"), groupedTap(page(rows)).assess(updated, SETTLE_MS))
    }

    @Test fun allVisibleRowsStayReachableWithinTheGroupBudget() {
        for (size in listOf(65, 123, 159, 160)) for (branch in listOf(1, 7, 22, 160)) {
            val rows = rows(size, branch)
            val page = page(rows)
            val groups = page.groups()
            assertTrue(groups.size in 1..8)
            assertTrue(groups.all { it.count in 1..24 && it.labels.size <= 2 })
            assertEquals(rows, groups.flatMap { group ->
                checkNotNull(page.inGroup(group.id)).items.map { it.target }
            })
        }
    }

    @Test fun groupsNeverSurfaceHiddenRowsOrVerificationText() {
        assertTrue(page(rows(64)).groups().isEmpty())
        val rows = rows().toMutableList()
        rows[0] = rows[0].copy(available = false)
        rows[1] = rows[1].copy(label = "Private", editor = true)
        rows[2] = rows[2].copy(label = "Password")
        val page = page(rows)
        val visible = page.groups().flatMap { checkNotNull(page.inGroup(it.id)).items }
        assertEquals(rows.drop(3), visible.map { it.target })
        assertTrue(page.copy(source = page.source.copy(needsUser = true)).groups().isEmpty())
    }
}
