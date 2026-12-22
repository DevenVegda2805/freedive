package dev.freedive

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentGeometryPayloadTest {
    private val window = WindowBounds(200, 100, 1000, 1700, rotation = 0, transitionAt = 91752)
    private val node = ControlNode("0.1", 1, "Button", "hidden_id", "hidden_unique")
    private val button = ControlTarget("Details", node, 300, 1200, 500, 1400, clickable = true)
    private val field = button.copy(label = "Query", editor = true, editable = true)
    private val source = ControlScreen("demo.private", 18731, listOf(field, button), visionSafe = true,
        editorSizes = listOf(0), windowBounds = window)
    private val turn = AgentTurn("Show details", source.forAgent("Home"), emptyList(), emptyList(),
        frame = ScreenFrame(source, TEST_JPEG, 0))

    @Test fun onlyImageRequestsIncludeCentersAndTheHintsCannotExposeNativeMetadata() {
        for (provider in listOf(ModelProvider.CHATGPT, ModelProvider.CUSTOM, ModelProvider.OPENAI)) {
            val visual = turn.messages(provider)
            val parts = visual.getJSONObject(1).getJSONArray("content")
            val body = JSONObject(parts.getJSONObject(0).getString("text"))
            assertEquals("[[2,250,750]]", body.getJSONArray("centers").toString())
            assertEquals("Details", body.getJSONArray("screen").getJSONArray(1).getString(1))
            for (local in listOf("demo.private", "18731", "91752", "hidden_id", "hidden_unique")) {
                assertFalse(visual.toString().contains(local))
            }
            val plain = turn.copy(frame = null).messages(provider)
            assertFalse(plain.toString().contains("centers"))
            body.remove("centers")
            assertEquals(plain.getJSONObject(1).getString("content"), body.toString())
            for (isolated in listOf(turn.copy(standalone = true), turn.copy(goal = "Write an email to Jo"))) {
                val request = isolated.messages(provider)
                assertFalse(request.toString().contains("centers"))
                assertFalse(request.toString().contains("AAAA"))
            }
        }
    }

    @Test fun fullScreenOfControlsAddsLessThanOneKiBOfCenterData() {
        val buttons = List(AGENT_MAX_ITEMS + 1) { button.copy(node = node.copy(source = it)) }
        val full = source.copy(targets = buttons, editorSizes = emptyList())
        val visual = turn.copy(screen = full.forAgent("Home"), frame = turn.frame?.copy(source = full))
            .messages(ModelProvider.CUSTOM)
        val content = visual.getJSONObject(1).getJSONArray("content")
        val body = JSONObject(content.getJSONObject(0).getString("text"))
        val centers = body.getJSONArray("centers")
        assertEquals(AGENT_MAX_ITEMS, centers.length())
        assertTrue(JSONObject().put("centers", centers).toString().encodeToByteArray().size < 1024)
    }
}
