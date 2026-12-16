package dev.freedive

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    private val session = Session()
    private val tide = Item(1, "Tide")
    private val screen = Screen(0, listOf(tide, Item(2, "Reef")))
    private val command = "Open Tide"

    @Test fun uniqueTargetAndSingleUse() {
        assertNull(session.confirm(command, screen))
        assertEquals(Action.Open(tide), session.preview(command, screen))
        assertEquals(Action.Open(tide), session.confirm(command, screen))
        assertNull(session.confirm(command, screen))
    }

    @Test fun noGuessing() {
        for (text in listOf("", "open", "delete Tide", "do not open Tide", "open Ti", "open Tide then send")) {
            assertNull(session.preview(text, screen))
        }
        for (items in listOf(
            listOf(tide, Item(3, "TIDE")),
            listOf(tide.copy(enabled = false)),
            listOf(tide, Item(1, "Other"))
        )) assertNull(session.preview(command, Screen(0, items)))
    }

    @Test fun staleApprovalIsConsumed() {
        for (changed in listOf(
            screen.copy(revision = 2),
            screen.copy(visible = screen.visible.reversed()),
            Screen(0, listOf(Item(4, "Tide"))),
            Screen(0, emptyList())
        )) {
            session.preview(command, screen)
            assertNull(session.confirm(command, changed))
            assertNull(session.confirm(command, screen))
        }
    }

    @Test fun editCancelAndFailedPreviewInvalidateApproval() {
        session.preview(command, screen)
        assertNull(session.confirm("Open Reef", screen))
        session.preview(command, screen)
        session.cancel()
        assertNull(session.confirm(command, screen))
        session.preview(command, screen)
        session.preview("send", screen)
        assertNull(session.confirm(command, screen))
    }

    @Test fun wifiRequiresFreshApproval() {
        val wifi = " open Wi-Fi settings "
        assertEquals(Action.WifiSettings, session.preview(wifi, screen))
        assertNull(session.confirm(wifi, screen.copy(revision = 1)))
        session.preview(wifi, screen)
        assertEquals(Action.WifiSettings, session.confirm(wifi, screen))
    }
}
