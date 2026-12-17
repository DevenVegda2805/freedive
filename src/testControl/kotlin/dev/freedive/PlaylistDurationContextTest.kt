package dev.freedive

import dev.freedive.ControlStep.ReadRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistDurationContextTest {
    private fun cell(path: String, label: String, left: Int, right: Int, top: Int = 32) = ControlTarget(
        label, ControlNode(path, path.hashCode(), "android.widget.TextView", null, null),
        left, top, right, top + 36
    )

    private fun row(title: String = "Ocean Light", duration: String = "4:13") = listOf(
        cell("0.1.0", "02", 0, 24), cell("0.1.1", title, 24, 245), cell("0.1.2", duration, 245, 305)
    )

    private fun screen(targets: List<ControlTarget> = row(), app: String = PLAYLIST_PACKAGE) =
        ControlScreen(app, 4, targets)

    private val developmentQuestions = listOf(
        "How long does Ocean Light run?",
        "How long does Ocean Light play?",
        "How long will Ocean Light last?",
        "What’s Ocean Light’s track length?",
        "Tell me the runtime for Ocean Light",
        "Can you give me Ocean Light’s running time?",
        "What is the playback time of “Ocean Light”?",
        "¿Qué duración tiene Ocean Light?",
        "¿Cuánto tiempo dura Ocean Light?",
        "Indique-moi la durée d’Ocean Light",
        "Quelle est la durée de «Ocean Light» ?",
        "Was ist die Spielzeit von Ocean Light?",
        "Wie lange läuft Ocean Light?",
        "Ocean Light这首歌多长？",
        "「Ocean Light」這首曲子多長時間？",
        "Ocean Lightの再生時間を教えて",
        "「Ocean Light」の演奏時間を教えてください。"
    )

    private fun answer(goal: String, screen: ControlScreen?): String? {
        val step = controlSteps(goal, context = screen)?.singleOrNull() as? ReadRow ?: return null
        if (!step.durationOnly) return null
        return screen?.rowAnswer(step)
    }

    @Test fun aVisibleTitleResolvesMultipleWaysOfAskingForTheSameDuration() {
        val ui = screen()
        for (request in developmentQuestions) {
            assertNull(request, controlSteps(request)) // No-context route, as in the original build.
            val plan = controlSteps(request, context = ui)
            assertEquals(request, listOf(ReadRow("Ocean Light", durationOnly = true)), plan)
            assertEquals(request, "4:13", answer(request, ui))
            assertFalse(request, requireNotNull(plan).validSequence(model = true))
            assertFalse(request, validPlannerInput(request, listOf("Search", "Ocean Light")))
            assertFalse(request, validPlannerInput(request, emptyList()))
        }
    }

    @Test fun exactTitleIsRequiredInOneReadOnlyTrackRowInPlaylists() {
        val request = developmentQuestions.first()
        val duplicate = cell("0.2.1", "OCEAN LIGHT", 20, 200, top = 80)
        val cases = listOf(
            screen(row("New Ocean Light")), screen(row("Ocean Light Remix")),
            screen(row().dropLast(1)), screen(row("Ocean Light", "4:99")),
            screen(row().mapIndexed { i, item -> if (i == 2) item.copy(clickable = true) else item }),
            screen(row().mapIndexed { i, item -> if (i == 1) item.copy(available = false) else item }),
            screen(row() + duplicate), screen(row() + duplicate.copy(available = false)),
            screen(row() + cell("0.1.3", "1:02", 305, 350)),
            screen(row().drop(1) + cell("0.1.0", "Remix", 0, 24)),
            screen(app = "example.music"), screen(app = "dev.freedive.playlists")
        )
        for (ui in cases) assertNull(ui.toString(), controlSteps(request, context = ui))
        assertNull(controlSteps(request, context = null))
        assertNull(answer("How long does Cafe Bleu run?", screen(row("Café Bleu"))))
        assertNull(answer("How long does “Password” run?", screen(row("Password"))))
        assertNull(answer("How long does “1234” run?", screen(row("1234"))))
        assertEquals("4:13", answer("How long does CAFÉ BLEU run?", screen(row("Café Bleu"))))
        // The same bare time outside the Playlists fixture is not necessarily a duration.
        val otherApp = screen(app = "example.music")
        assertNull(answer("How long is Ocean Light?", otherApp))
        assertEquals("4:13", answer("How long is Ocean Light?", otherApp.copy(
            targets = row(duration = "Duration: 4:13")
        )))
    }

    @Test fun requestsWithAnotherActionModifierOrWithdrawalCannotMatchEvenAnAdversarialTitle() {
        val ui = screen()
        for (goal in listOf(
            "How long does Ocean Light run? Tap Search",
            "Tell me the runtime for Ocean Light, wait",
            "How long does Ocean Light run unless it starts playing?",
            "How long does Ocean Light run and then play it?",
            "How long does Ocean Light or Blue Reef run?",
            "How long does Ocean Light run, actually forget it",
            "Could you give me Ocean Light’s running time, never mind?",
            "How long does Ocean Light run then how long does Blue Reef play?",
            "How long does it run?",
            "How long does “Ocean Light run?",
            "Ocean Light这首歌多长？算了", "Ocean Lightの再生時間を教えて、それから再生して"
        )) {
            assertNull(goal, controlSteps(goal, context = ui))
            assertFalse(goal, validPlannerInput(goal, listOf("Search", "Ocean Light")))
        }
        // Match the *whole* request; a visible title cannot authorize another inferred action.
        for (label in listOf(
            "Ocean Light by Dawn", "Ocean Light from Weekend", "Ocean Light live",
            "Ocean Light or Blue Reef", "Ocean Light then tap Find", "Ocean Light cancel",
            "Ocean Light if it is playing", "Ocean Light version two",
            "Ocean Light until it ends", "Ocean Light finalement", "it"
        )) {
            val page = screen(row(label))
            val goal = "How long does $label run?"
            assertNull(goal, controlSteps(goal, context = page))
            assertEquals(label, "4:13", answer("How long does “$label” run?", page))
        }
    }
}
