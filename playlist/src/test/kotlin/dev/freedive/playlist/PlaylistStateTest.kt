package dev.freedive.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistStateTest {
    private val list = PlaylistState()
    private val token = list.revision

    @Test fun openOnceThenVerifyByQueryingTheDetail() {
        assertEquals(OPEN, list.action(true))
        val detail = checkNotNull(list.perform(OPEN, WEEKEND, token, true))
        assertTrue(detail.detail)
        assertEquals(BACK, detail.action(true))
        assertEquals(token, detail.revision)
        assertNull(detail.perform(OPEN, WEEKEND, token, true))
        val returned = checkNotNull(detail.perform(BACK, WEEKEND, token, true))
        assertEquals(OPEN, returned.action(true))
        assertNull(returned.perform(OPEN, WEEKEND, token, true))
    }

    @Test fun unavailableScreensCannotAdvertiseOrPerformAnAction() {
        assertNull(list.action(false))
        assertNull(list.perform(OPEN, WEEKEND, token, false))
        val detail = checkNotNull(list.perform(OPEN, WEEKEND, token, true))
        assertNull(detail.action(false))
        assertNull(detail.perform(BACK, WEEKEND, token, false))
    }

    @Test fun rejectIncompleteOrUnrelatedArguments() {
        assertNull(list.perform(BACK, WEEKEND, token, true))
        assertNull(list.perform("Open Weekend", WEEKEND, token, true))
        assertNull(list.perform(OPEN, "Weekend", token, true))
        assertNull(list.perform(OPEN, null, token, true))
        assertNull(list.perform(OPEN, WEEKEND, null, true))
        assertNull(list.perform(OPEN, WEEKEND, "", true))
    }

    @Test fun searchHidesDirectActionsAndRevokesTheOriginalApproval() {
        val search = list.search()
        assertTrue(search.searching)
        assertNotEquals(token, search.revision)
        assertNull(search.action(true))
        assertNull(search.perform(OPEN, WEEKEND, token, true))
        assertNull(search.perform(BACK, WEEKEND, search.revision, true))
        val restored = search.backToList()
        assertEquals(OPEN, restored.action(true))
        assertNull(restored.perform(OPEN, WEEKEND, token, true))
        assertTrue(list.replace().search().backToList().remixed)
        val duplicate = list.toggleDuplicate()
        assertEquals(duplicate, duplicate.search())
    }

    @Test fun duplicatesBlockEvenFreshRequests() {
        val duplicate = list.toggleDuplicate()
        assertNull(duplicate.action(true))
        assertNull(duplicate.perform(OPEN, WEEKEND, duplicate.revision, true))
        val restored = duplicate.toggleDuplicate()
        assertEquals(OPEN, restored.action(true))
        assertNull(restored.perform(OPEN, WEEKEND, token, true))
    }

    @Test fun sameNameAfterReplacementPauseOrRecreationRequiresFreshRevision() {
        for (changed in listOf(list.replace(), list.invalidate(), PlaylistState())) {
            assertNotEquals(token, changed.revision)
            assertNull(changed.perform(OPEN, WEEKEND, token, true))
            assertEquals(BACK, changed.perform(OPEN, WEEKEND, changed.revision, true)?.action(true))
        }
    }
}
