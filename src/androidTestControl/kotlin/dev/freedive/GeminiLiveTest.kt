package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveTest {
    private val google = ModelProvider.GEMINI
    private val gemini = PlannerConfig(google.url, "gemini-2.5-flash", "google-only", provider = google)
    private val openai = PlannerConfig(ModelProvider.OPENAI.url, "example", "openai-only", provider = ModelProvider.OPENAI)
    private val sdp = "v=0\r\nm=audio 9\r\nm=video 9\r\nm=application 9\r\n"

    private fun Request.googleBody(path: String): JSONObject {
        assertEquals("POST", method)
        assertTrue(checkNotNull(body).isOneShot())
        assertEquals("https://generativelanguage.googleapis.com/v1beta/interactions$path", url.toString())
        assertEquals("google-only", header("x-goog-api-key"))
        assertEquals(null, header("Authorization"))
        val payload = Buffer().apply { checkNotNull(body).writeTo(this) }.readUtf8()
        assertFalse(payload.contains("google-only") || payload.contains("openai-only"))
        return JSONObject(payload)
    }

    @Test fun conversationStartsWithoutToolsHistoryOrPlannerCredentials() {
        val setup = GeminiLive.create(gemini).googleBody("")
        assertEquals(setOf("model", "store", "system_instruction"), setup.keys().asSequence().toSet())
        assertEquals("gemini-live-1", setup.getString("model"))
        assertFalse(setup.getBoolean("store"))
        val id = GeminiLive.id("""{"id":"test_1","status":"idle"}""")
        val offer = GeminiLive.offer(gemini, id, sdp).googleBody("/test_1:webrtc")
        assertEquals(1, offer.length())
        assertEquals(sdp, offer.getString("offer_sdp"))
        val answer = GeminiLive.answer(id, JSONObject().put("answer_sdp", sdp).toString())
        assertEquals(id, answer.id)
        assertEquals(sdp, answer.sdp)
        assertEquals("gemini-2.5-flash", gemini.model)
    }

    @Test fun credentialsCannotCrossProvidersOrHosts() {
        assertTrue(runCatching { gemini.liveOffer(sdp) }.isFailure)
        for (config in listOf(openai, PlannerConfig(google.url, gemini.model, "custom-only"),
            PlannerConfig(openai.baseUrl, gemini.model, "google-only", provider = google),
            PlannerConfig(google.url, gemini.model, provider = google), PlannerConfig.phone())) {
            assertTrue(runCatching { GeminiLive.create(config) }.isFailure)
            assertTrue(runCatching { GeminiLive.offer(config, "valid", sdp) }.isFailure)
        }
        val valid = GeminiLive.create(gemini)
        ModelTransport().use { transport ->
            assertTrue(runCatching { transport.call(valid, ModelProvider.OPENAI) }.isFailure)
            val moved = valid.newBuilder().url("https://example.test/v1beta/interactions").build()
            assertTrue(runCatching { transport.call(moved, google) }.isFailure)
            val mixed = valid.newBuilder().header("Authorization", "Bearer openai-only").build()
            assertTrue(runCatching { transport.call(mixed, google) }.isFailure)
        }
    }

    @Test fun theInteractionCannotChangeTheRouteOrEnableAStaleSession() {
        for (id in listOf("", ".", "..", "../v1", "a/b", "a?key", "a#b", "a%2fb", "a".repeat(600))) {
            assertTrue(runCatching { GeminiLive.id(JSONObject().put("id", id).toString()) }.isFailure)
            assertTrue(runCatching { GeminiLive.offer(gemini, id, sdp) }.isFailure)
        }
        for (body in listOf(
            """{"id":"one","id":"duplicate"}""", """{"id":"one","status":"failed"}""",
            """{"id":"one","status":"completed"}""", """{"id":"one","status":"cancelled"}""",
            """{"id":"one","model":"other"}""", """{"id":"one","error":{}}""", """{"id":"one","store":true}"""
        )) {
            assertTrue(runCatching { GeminiLive.id(body) }.isFailure)
        }
        val stale = JSONObject().put("answer_sdp", sdp).put("interaction_id", "other")
        assertTrue(runCatching { GeminiLive.answer("one", stale.toString()) }.isFailure)
        for (invalid in listOf("", "v=0", sdp.replace("video 9", "video 0"),
            sdp.replace("audio", "other"), sdp.replace("application", "other"),
            sdp.replace("video 9", "video 9\r\na=inactive"), sdp.replace("audio 9", "audio 0"), sdp + "x".repeat(96_000))) {
            val body = JSONObject().put("answer_sdp", invalid)
            assertTrue(runCatching { GeminiLive.answer("one", body.toString()) }.isFailure)
        }
    }

    @Test fun eachHandshakeStepRequiresTheSameCurrentSessionAndAccess() {
        val previous = ModelSession.current
        val model = ModelSession(gemini, null)
        try {
            ModelSession.current = model
            assertTrue(runCatching { model.geminiLiveCreateRequest() }.isFailure)
            model.access = ScreenAccess.CONTROLS
            ModelTransport().use { open ->
                val other = ModelSession(gemini, null, open).apply { access = ScreenAccess.CONTROLS }
                assertTrue(runCatching { other.geminiLiveCreateRequest() }.isFailure)
                assertTrue(runCatching { other.geminiLiveOfferRequest("other", sdp) }.isFailure)
            }
            model.geminiLiveCreateRequest().request().googleBody("")
            model.access = ScreenAccess.GOAL
            assertTrue(runCatching { model.geminiLiveOfferRequest("old", sdp) }.isFailure)
            model.access = ScreenAccess.CONTROLS
            ModelSession.current = ModelSession(gemini, null)
            assertTrue(runCatching { model.geminiLiveCreateRequest() }.isFailure)
            assertTrue(runCatching { model.geminiLiveOfferRequest("old", sdp) }.isFailure)
        } finally {
            ModelSession.current = previous
        }
    }

    @Test fun choosingGeminiLeavesAnotherKeyBehindAndKeepsLiveOutOfTheChatPicker() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val previous = ModelSession.current
        val original = ModelSession(openai, null)
        ModelSession.current = original
        var host: android.app.Activity? = null
        try {
            val activity = inst.startActivitySync(Intent(inst.targetContext, ModelSettings::class.java)
                .setAction(LiveSettings.CHOOSE_GEMINI)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            host = activity
            activity.awaitCommandFocus()
            inst.runOnMainSync {
                val name = activity.findViewById<EditText>(R.id.model_id)
                val key = activity.findViewById<EditText>(R.id.model_token)
                val use = activity.findViewById<View>(R.id.model_apply)
                assertTrue(name.text.isEmpty() && key.text.isEmpty())
                key.setText(gemini.token)
                name.setText(GeminiLive.MODEL)
                use.performClick()
                assertSame(original, ModelSession.current)
                assertEquals(activity.getString(R.string.gemini_planner_hint), name.error.toString())
                name.setText(gemini.model)
                use.performClick()
                val selected = checkNotNull(ModelSession.current)
                assertEquals(google, selected.config.provider)
                assertEquals(gemini.model, selected.config.model)
                assertEquals(ScreenAccess.GOAL, selected.access)
                assertTrue(key.text.isEmpty())
            }
        } finally {
            inst.runOnMainSync {
                host?.finish()
                ModelSession.current = previous
            }
        }
    }
}
