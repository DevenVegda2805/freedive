package dev.freedive

import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveProtocolTest {
    private val openai = ModelProvider.OPENAI
    private fun config(model: String) = PlannerConfig(openai.url, model, "example-key", provider = openai)

    @Test fun aNotificationFromAnEarlierCallCannotStopItsReplacement() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val old = liveStopAction(context, "old")
        val current = liveStopAction(context, "current")
        try {
            assertFalse(old == current)
        } finally {
            old.cancel()
            current.cancel()
        }
    }

    @Test fun anOfferWithAnUncertainOutcomeCannotBeResent() {
        assertTrue(UnknownHostException().unsentLiveOffer())
        assertTrue(ConnectException().unsentLiveOffer())
        assertFalse(SocketTimeoutException().unsentLiveOffer())
        assertFalse(IOException().unsentLiveOffer())
    }

    @Test fun offerUsesOnlyTheSelectedOpenAiKeyAndNegotiatesClientDelegation() {
        val request = config("example-chat").liveOffer("example-offer")
        assertEquals("https://api.openai.com/v1/live/sessions", request.url.toString())
        assertEquals("Bearer example-key", request.header("Authorization"))
        assertTrue(checkNotNull(request.body).isOneShot())
        val text = Buffer().apply { request.body!!.writeTo(this) }.readUtf8()
        assertFalse(text.contains("example-key"))
        val body = JSONObject(text)
        val session = body.getJSONObject("session")
        assertEquals("gpt-live-1.2", session.getString("model"))
        assertFalse(session.getBoolean("store"))
        assertEquals("client", session.getJSONObject("delegation").getString("type"))
        assertEquals(800, session.getJSONObject("delegation").getInt("acknowledgement_delay_ms"))
        assertEquals("webrtc", body.getJSONObject("transport").getString("type"))
        assertEquals("example-offer", body.getJSONObject("transport").getString("sdp"))
    }

    @Test fun accountKeysCustomServersAndVoiceModelsNeverBecomeVideoPlanners() {
        val account = ProviderAccount.chatGpt("example", JSONObject()
            .put("scope", "chatgpt.tokens.use.direct").put("token_type", "Bearer")
            .put("access_token", "synthetic").put("expires_in", 3600))
        listOf(PlannerConfig("https://example.test/v1", "test", "example-key"),
            PlannerConfig(openai.url, "test", "example-key"),
            PlannerConfig(openai.url, "test", provider = ModelProvider.CHATGPT, account = account),
            PlannerConfig.phone(), config("gpt-live-1.2"), config("gpt-realtime-2.1")
        ).forEach {
            assertFalse(it.supportsLiveVideo)
            assertTrue(runCatching { it.liveOffer("offer") }.isFailure)
        }
        val catalog = """{"data":[{"id":"example"},{"id":"gpt-live-1.2"},{"id":"gpt-realtime"}]}""".toByteArray()
        val models = parseModelCatalog(catalog, openai).map { it.id }
        assertEquals(listOf("example", "gpt-realtime"), models)
        assertEquals(listOf("example"), models.filter { openai.acceptsPlanner(it, allowRealtime = false) })
    }

    @Test fun answerMustAcceptAudioVideoAndTheEventChannel() {
        val answer = """{"session":{"id":"test"},"transport":{"type":"webrtc","sdp":"v=0\r\nm=audio 1\r\nm=video 2\r\nm=application 3\r\n"}}"""
        assertEquals("test", LiveAnswer.parse(answer).id)
        for (bad in listOf(answer.replace("webrtc", "http"), answer.replace("m=video", "other"),
            answer.replace("m=application", "other"), answer.replace("m=video 2", "m=video 0"),
            answer.replace("m=audio 1", "m=audio 65536"), answer.replace("v=0", "v=01"),
            answer.replace("m=application 3", "m=application 0"),
            answer.replace("m=video 2", "m=video 2\\r\\na=inactive"),
            answer.replace("m=video 2", "m=video 2\\r\\nm=audio 2"),
            answer.replaceFirst("{", "{\"session_id\":\"other\","),
            answer.replaceFirst("{", "{\"error\":{},"),
            answer.replace("test", ""), answer.replace("test", "a".repeat(257)), answer.replace("m=audio", "other"),
            answer.replace("\"id\":", "\"id\":null,\"id\":"))) {
            assertTrue(bad.take(160), runCatching { LiveAnswer.parse(bad) }.isFailure)
        }
    }

    @Test fun anOpenAiAnswerCannotEnableSessionStorage() {
        val session = JSONObject().put("id", "live_test").put("model", LIVE_MODEL)
        val transport = JSONObject().put("type", "webrtc")
            .put("sdp", "v=0\r\nm=audio 9\r\nm=video 9\r\nm=application 9\r\n")
        val answer = JSONObject().put("session", session).put("transport", transport)
        assertEquals("live_test", LiveAnswer.parse(answer.toString()).id)
        session.put("store", false)
        assertEquals("live_test", LiveAnswer.parse(answer.toString()).id)
        for (value in listOf(true, "false", 0, JSONObject.NULL)) {
            session.put("store", value)
            assertTrue("Accepted store=$value", runCatching { LiveAnswer.parse(answer.toString()) }.isFailure)
        }
    }

    @Test fun theResolvedSessionMustUseTheSelectedModelAndClientDelegation() {
        val session = JSONObject().put("id", "live_test").put("model", LIVE_MODEL).put("status", "active")
            .put("delegation", JSONObject().put("type", "client"))
        assertEquals("live_test", session.liveSessionId())
        for ((name, value) in listOf("model" to "other", "status" to "closed",
            "delegation" to JSONObject().put("type", "responses"),
            "triggers" to org.json.JSONArray().put(JSONObject()))) {
            val changed = JSONObject(session.toString()).put(name, value)
            assertTrue(name, runCatching { changed.liveSessionId() }.isFailure)
        }
    }

    @Test fun onlyFreshUnconsumedInputCanSupplyAnAction() {
        val transcript = LiveTranscript()
        assertNull(transcript.delegate("empty", 300))
        transcript.append("Find", 360, 420)
        transcript.append(" dandelions", 500, 790)
        assertEquals("Find dandelions", transcript.delegate("first", 800))
        assertNull(transcript.delegate("new-id", 900))
        assertTrue(runCatching { transcript.delegate("first", 990) }.isFailure)
        transcript.append("Open Clock", 1010, 1390)
        assertNull(transcript.delegate("stale", 5000))
        transcript.append("Open Calculator", 5100, 5200)
        assertTrue(transcript.answered(5300))
        assertNull(transcript.delegate("answered", 5400))
    }

    @Test fun correctionLateSpeechAndOversizeInputsCannotAuthorizeAnEarlierAction() {
        val speech = LiveTranscript()
        speech.append("Open Clock", 10, 80)
        speech.append(" please", 90, 400)
        assertNull(speech.delegate("early", 210))
        speech.append("Open Clock", 240, 390)
        assertNull(speech.delegate("late", 500))
        speech.append("Open Clock", 510, 560)
        speech.append("x".repeat(MAX_GOAL), 561, 570)
        assertNull(speech.delegate("oversize", 600))
        speech.append("stop", 700, 720)
        assertNull(speech.delegate("stop", 730))
        speech.close()
        val next = LiveTranscript()
        next.append("Open Clock", 800, 850)
        assertFalse(next.answered(820))
        assertEquals("Open Clock", next.delegate("fresh", 920))
    }

    @Test fun aPartialStopCanSurviveDelegationButCannotAuthorizeASuffix() {
        val speech = LiveTranscript()
        assertFalse(speech.stopAfterPause("Stop sh", 100, 180))
        speech.append("Stop sh", 100, 180)
        assertNull(speech.delegate("prefix", 180))
        assertTrue(speech.stopAfterPause("aring", 180, 300))
        speech.close()
        assertNull(speech.delegate("stale", 350))
        assertTrue(LiveTranscript().stopAfterPause("stop", 10, 40))
    }
}
