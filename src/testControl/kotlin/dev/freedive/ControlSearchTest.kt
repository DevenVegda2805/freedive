package dev.freedive

import dev.freedive.ControlStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlSearchTest {
    private fun node(id: Int, label: String) = ControlTarget(
        label, ControlNode("0.$id", id, null, null, null), 0, id * 100, 250, id * 100 + 90, clickable = true
    )
    private val start = node(1, "Search")
    private val song = node(2, "Song").copy(editor = true, editable = true, clickable = false)
    private val find = node(3, "Find")
    private val request = Search("Sea Glass")
    private fun screen(vararg controls: ControlTarget) = ControlScreen("test", 1, controls.toList())

    @Test fun aSearchBindsOnlyToTheVisibleForm() {
        val home = screen(start)
        val form = screen(song, find)
        val plan = ControlPlan(listOf(request), model = false, quick = true, started = 10L)
        assertTrue(plan.prepareSearch(home))
        assertEquals(listOf(Tap("Search"), request), plan.steps)
        assertFalse(home.canContinue(plan.current, request, screen(start, find)))
        assertTrue(home.canContinue(plan.current, request, form))
        plan.advance(home)
        assertTrue(plan.prepareSearch(form))
        assertEquals(listOf(Tap("Search"), Type("Song", "Sea Glass"), Tap("Find")), plan.steps)
        assertEquals(Decision.REVIEW, form.decision(plan.current, false, true))
        assertEquals(10L, plan.started)
        plan.advance(form)
        assertEquals("Sea Glass", plan.entries.single().text)
        assertTrue(plan.last)
    }

    @Test fun doNotGuessAtAFormOrLoopBackToTheOpener() {
        val occupied = song.copy(editable = false)
        val other = song.copy(node = song.node.copy(path = "0.5"), label = "Artist")
        for (page in listOf(
            screen(find), screen(song), screen(occupied, find), screen(song, other, find),
            screen(song, find, start), screen(song.copy(label = "Password"), find),
            screen(song, find.copy(available = false)), screen(start.copy(checked = false)),
            screen(start, start.copy(available = false)), screen(song, node(3, "Send"))
        )) assertNull(page.searchSteps(request, canOpen = true))
        assertNull(screen(start).searchSteps(request, canOpen = false))
        assertNull(screen(start).searchSteps(Search("418392"), canOpen = true))
        assertEquals(listOf(Type("Song", "Sea Glass"), Tap("Find")),
            screen(song, find).searchSteps(request, canOpen = true))
    }

    @Test fun searchAndRowCommandsStayStandaloneAndLocal() {
        for (text in listOf("Search this app for “Sea Glass”", "Search here for Sea Glass",
            "在此应用搜索“Sea Glass”", "Busca “Sea Glass” en esta app", "Cherche dans cette appli “Sea Glass”",
            "Suche in dieser App nach “Sea Glass”", "このアプリで「Sea Glass」を検索")) {
            assertEquals(text, listOf(request), controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Search")))
            assertNull(controlSteps("Tap Search then $text"))
        }
        for (text in listOf("Read the row for Sea Glass", "Read row with “Sea Glass”", "读取“Sea Glass”所在行",
            "Lee la fila de “Sea Glass”", "Lis la ligne de “Sea Glass”", "Lies die Zeile für “Sea Glass”",
            "「Sea Glass」の行を読んで")) {
            assertEquals(text, listOf(ReadRow("Sea Glass")), controlSteps(text))
            assertFalse(text, validPlannerInput(text, listOf("Song")))
        }
        assertNull(controlSteps("Search this app for Sea Glass then tap Send"))
        assertNull(controlSteps("Read row for Song then tap Find"))
    }
}
