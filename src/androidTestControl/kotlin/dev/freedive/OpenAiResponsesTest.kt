package dev.freedive

import android.os.SystemClock.elapsedRealtime
import androidx.test.filters.SdkSuppress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Capture the actual outbound request before any connection or DNS lookup.
class OpenAiResponsesTest {
    private val provider = ModelProvider.OPENAI
    private val goal = AgentTurn("What is here?", null, emptyList(), emptyList())
    private val answer = """{"answer":"A folder."}"""
    private val streams = listOf("gpt-5.2-pro", "gpt-5.2-pro-2025-12-11", "gpt-5.4-pro", "gpt-5.4-pro-2026-03-05",
        "gpt-5.3-codex")
    private val complete = listOf("gpt-5.5-pro", "gpt-5.5-pro-2026-04-23")

    private fun config(id: String) = PlannerConfig(provider.url, id, "example-key", provider = provider)

    private fun response(text: String): String {
        val part = """{"type":"output_text","text":${JSONObject.quote(text)}}"""
        val item = """{"type":"message","role":"assistant","status":"completed","content":[$part]}"""
        return """{"status":"completed","output":[{"type":"reasoning"},$item],"usage":{"input_tokens":12,"output_tokens":7}}"""
    }

    private fun event(body: String) = """data: {"type":"response.completed","response":$body}""" + "\n\n"

    private fun submit(
        id: String, reply: String, turn: AgentTurn? = goal, status: Int = 200
    ): Pair<JSONObject, PlannerResult> {
        val requests = mutableListOf<Request>()
        val streaming = id in streams
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            requests.add(chain.request())
            val type = if (streaming && status == 200) "text/event-stream" else "application/json"
            Response.Builder().request(chain.request()).code(status).protocol(Protocol.HTTP_1_1)
                .message("synthetic").body(reply.toResponseBody(type.toMediaType())).build()
        }.build()
        val result = ModelTransport(http).use { transport ->
            val client = PlannerClient(config(id), transport)
            if (turn == null) client.plan("Open Camera") else client.next(turn)
        }
        val request = requests.single()
        assertEquals("https://api.openai.com/v1/responses", request.url.toString())
        assertEquals("Bearer example-key", request.header("Authorization"))
        assertEquals(streaming, request.header("Accept").orEmpty().contains("text/event-stream"))
        val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
        assertEquals(id, body.getString("model"))
        assertFalse(body.getBoolean("store"))
        assertFalse(body.getBoolean("background"))
        assertEquals(streaming, body.getBoolean("stream"))
        assertEquals(outputBudget(turn), body.getInt("max_output_tokens"))
        assertFalse(body.has("messages") || body.has("temperature") || body.has("reasoning_effort"))
        assertFalse(body.has("previous_response_id") || body.has("conversation") || body.has("tools"))
        assertFalse(body.toString().contains("example-key"))
        return body to result
    }

    @Test fun officialAliasesUseOnlyTheirDocumentedResponsesFormat() {
        for (id in streams + complete) {
            val reply = response(answer)
            val (body, result) = submit(id, if (id in streams) event(reply) else reply)
            val input = JSONObject(body.getJSONArray("input").getJSONObject(0).getString("content"))
            assertEquals(setOf("goal"), input.keys().asSequence().toSet())
            assertEquals(AgentAction.Answer("A folder."), result.action)
            assertEquals(PlannerUsage(12, 7), result.usage)
            assertNull(result.error)
        }
    }

    @Test fun onlyOneExplicitFinalMessageAfterCommentaryCanCompleteTheRequest() {
        val final = JSONObject(response(answer)).getJSONArray("output").getJSONObject(1).put("phase", "final_answer")
        val update = JSONObject(response("""{"open":"Maps"}""")).getJSONArray("output").getJSONObject(1)
            .put("phase", "commentary")
        fun output(vararg parts: JSONObject) = JSONObject(response(answer))
            .put("output", org.json.JSONArray(parts.toList())).toString()
        for (id in listOf(streams.first(), complete.first())) {
            fun reply(body: String) = submit(id, if (id in streams) event(body) else body).second
            assertEquals(AgentAction.Answer("A folder."), reply(output(update, final)).action)
            assertEquals(PlannerError.INVALID_REPLY, reply(output(update)).error)
            assertEquals(PlannerError.INVALID_REPLY, reply(output(final, final)).error)
            assertEquals(PlannerError.INVALID_REPLY, reply(output(final, update)).error)
            assertEquals(PlannerError.INVALID_REPLY, reply(output(JSONObject(final.toString()).put("phase", "unknown"))).error)
            assertEquals(PlannerError.PROVIDER_REFUSED,
                reply(output(update, final).replaceFirst("output_text", "refusal")).error)
        }
        val preview = StringBuilder()
        fun frame(data: String) = "data: $data\n\n"
        val stream = frame("""{"type":"response.output_item.added","output_index":0,"item":$update}""") +
            frame("""{"type":"response.output_text.delta","output_index":0,"delta":"intermediate"}""") +
            frame("""{"type":"response.output_item.added","output_index":1,"item":$final}""") +
            frame("""{"type":"response.output_text.delta","output_index":1,"delta":${JSONObject.quote(answer)}}""") +
            event(output(update, final))
        val result = chatGptReply(stream.byteInputStream(), goal.goal, emptyList(), agent = true) { preview.append(it) }
        assertEquals(AgentAction.Answer("A folder."), result.action)
        assertEquals(answer, preview.toString())
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun proImagesAndManualStepsKeepTheirSeparateEnvelopes() {
        val source = ControlScreen("demo", 8, emptyList(), visionSafe = true,
            windowBounds = WindowBounds(0, 0, 400, 800, 0, 900))
        val frame = ScreenFrame(source, TEST_JPEG, elapsedRealtime())
        val visual = goal.copy(screen = source.forAgent("Home"), frame = frame)
        val (body, result) = submit(streams.first(), event(response(answer)), visual)
        val parts = body.getJSONArray("input").getJSONObject(0).getJSONArray("content")
        assertEquals("input_text", parts.getJSONObject(0).getString("type"))
        assertEquals("input_image", parts.getJSONObject(1).getString("type"))
        assertEquals(frame.image, parts.getJSONObject(1).getString("image_url"))
        assertNull(result.error)
        val plan = submit(complete.first(), response("""[{"open":"CAMERA"}]"""), turn = null).second
        assertEquals(listOf(ControlStep.Open(Destination.CAMERA)), plan.steps)
    }

    @Test fun refusalsPartialMessagesAndAuthenticationErrorsNeverRetryOnAnotherRoute() {
        val refusal = response(answer).replace("output_text", "refusal")
        val interrupted = """{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"}}"""
        val partial = response(answer).replace("completed", "in_progress")
        for (id in listOf(streams.first(), complete.first())) {
            fun error(value: String) = submit(id, if (id in streams) event(value) else value).second.error
            assertEquals(PlannerError.PROVIDER_REFUSED, error(refusal))
            assertEquals(PlannerError.OUTPUT_LIMIT, error(interrupted))
            assertEquals(PlannerError.INVALID_REPLY, error(partial))
            assertEquals(PlannerError.INVALID_REPLY, error(response(answer).replace("reasoning", "function_call")))
            assertEquals(PlannerError.INVALID_REPLY, error(response(answer).replaceFirst("{", """{"status":"completed",""")))
            assertEquals(PlannerError.KEY, error("""{"status":"failed","error":{"code":401,"message":"synthetic"}}"""))
            assertEquals(PlannerError.KEY, submit(id, "{}", status = 401).second.error)
        }
    }

    @Test fun retiredModelsAreUnavailableAndCustomAliasesKeepTheirChosenServer() {
        for (id in listOf("gpt-5-pro", "o1-pro", "o3-pro", "gpt-5.2-codex", "gpt-5.2-pro-unknown")) {
            assertFalse(id, config(id).isValid)
        }
        assertTrue(config("gpt-realtime-2.1-mini").isRealtime)
        for (id in streams + complete) {
            assertFalse(config(id).isRealtime)
            assertTrue(config(id).supportsLiveVideo)
            assertFalse(PlannerConfig(provider.url, id, provider = provider).isValid)
            assertNull(PlannerConfig("https://example.test/v1", id, "example-key", provider = provider).endpoint)
            val other = PlannerConfig("https://example.test/v1", id)
            assertEquals("https://example.test/v1/chat/completions", other.endpoint.toString())
            assertFalse(other.supportsLiveVideo)
        }
    }

    @Test fun stopDiscardsRepliesAlreadyInFlight() {
        for (id in listOf(streams.first(), complete.first())) {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                val reply = response(answer)
                val body = if (id in streams) event(reply).toResponseBody("text/event-stream".toMediaType())
                    else reply.toResponseBody("application/json".toMediaType())
                Response.Builder().request(chain.request()).code(200).protocol(Protocol.HTTP_1_1)
                    .message("synthetic").body(body).build()
            }.build()
            ModelTransport(http).use { transport ->
                val client = PlannerClient(config(id), transport)
                val task = FutureTask { client.next(goal) }
                Thread(task).start()
                try {
                    assertTrue(started.await(5, TimeUnit.SECONDS))
                    client.cancel()
                    release.countDown()
                    val result = task.get(5, TimeUnit.SECONDS)
                    assertEquals(PlannerError.CANCELLED, result.error)
                    assertNull(result.action)
                } finally {
                    release.countDown()
                    client.cancel()
                }
            }
        }
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun unboundOrPrivateImagesNeverReachHttp() {
        val source = ControlScreen("demo", 8, emptyList(), visionSafe = true,
            windowBounds = WindowBounds(0, 0, 400, 800, 0, 900))
        var uploads = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            uploads++
            Response.Builder().request(chain.request()).code(400).protocol(Protocol.HTTP_1_1)
                .message("synthetic").body("{}".toResponseBody("application/json".toMediaType())).build()
        }.build()
        ModelTransport(http).use { transport ->
            for (id in listOf(streams.first(), complete.first(), "gpt-5-mini")) {
                for (unsafe in listOf(source.copy(windowBounds = null), source.copy(visionSafe = false),
                    source.copy(needsUser = true))) {
                    val frame = ScreenFrame(unsafe, TEST_JPEG, elapsedRealtime())
                    val visual = goal.copy(screen = unsafe.forAgent("Home"), frame = frame)
                    val result = PlannerClient(config(id), transport).next(visual)
                    assertEquals(0, uploads)
                    assertEquals(PlannerError.REFUSED, result.error)
                }
                val frame = ScreenFrame(source, TEST_JPEG, elapsedRealtime())
                fun reject(photo: ScreenFrame, error: PlannerError) {
                    val visual = goal.copy(screen = source.forAgent("Home"), frame = photo)
                    assertEquals(error, PlannerClient(config(id), transport).next(visual).error)
                    assertEquals(0, uploads)
                }
                reject(frame.copy(source = source.copy(windowId = 9)), PlannerError.REFUSED)
                reject(frame.copy(image = "https://example.test/image.jpg"), PlannerError.REFUSED)
                reject(frame.copy(capturedAt = 0), PlannerError.EXPIRED_IMAGE)
            }
        }
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun slowConnectionSetupCannotWriteAnExpiredImageBody() {
        val source = ControlScreen("demo", 8, emptyList(), visionSafe = true,
            windowBounds = WindowBounds(0, 0, 400, 800, 0, 900))
        val upload = Buffer()
        var attempts = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            attempts++
            // Simulate a slow connection after Call.execute() but before the first body byte.
            android.os.SystemClock.sleep(MAX_FRAME_AGE_MS + 150)
            chain.request().body!!.writeTo(upload)
            Response.Builder().request(chain.request()).code(200).protocol(Protocol.HTTP_1_1)
                .message("synthetic").body(response(answer).toResponseBody("application/json".toMediaType())).build()
        }.build()
        ModelTransport(http).use { transport ->
            val frame = ScreenFrame(source, TEST_JPEG, elapsedRealtime())
            val visual = goal.copy(screen = source.forAgent("Home"), frame = frame)
            val result = PlannerClient(config(complete.first()), transport).next(visual)
            assertEquals(1, attempts)
            assertEquals(0L, upload.size)
            assertEquals(PlannerError.EXPIRED_IMAGE, result.error)
            assertNull(result.action)
        }
    }
}
