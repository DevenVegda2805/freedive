package dev.freedive

import android.util.Base64
import androidx.test.filters.SdkSuppress
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import okio.buffer
import okio.sink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeChannelTest {
    private val bounds = WindowBounds(0, 0, 400, 800, rotation = 0, transitionAt = 900)
    private val page = ControlScreen("demo.home", 8, emptyList(), visionSafe = true, windowBounds = bounds).forAgent("Home")
    private val frame = """{"app":"Home","screen":[]}"""
    private val turn = AgentTurn("Draw two lines", page, emptyList(), emptyList())
    private val drawing = """{"draw":[[0,3,20,35,80,35],[4,3,20,65,80,65]]}"""

    // Small, uncompressed text frames keep these tests on loopback with no account or tools.
    internal class Peer(socket: Socket) {
        private val input = socket.source().buffer()
        private val output = socket.sink().buffer()
        private lateinit var metadata: JSONObject
        private lateinit var replyId: String
        val skipped = mutableListOf<JSONObject>()

        init {
            socket.soTimeout = 5000
            assertEquals("GET /v1/realtime?model=demo HTTP/1.1", input.readUtf8LineStrict())
            val headers = generateSequence { input.readUtf8LineStrict() }.takeWhile { it.isNotEmpty() }.toList()
            assertFalse(headers.any { it.startsWith("Authorization:", true) })
            val key = headers.single { it.startsWith("Sec-WebSocket-Key:", true) }.substringAfter(':').trim()
            val hash = MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray())
            val accept = Base64.encodeToString(hash, Base64.NO_WRAP)
            output.writeUtf8("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n" +
                "Connection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n").flush()
            send(JSONObject().put("type", "session.created"))
            val session = read("session.update").getJSONObject("session")
            assertEquals("realtime", session.getString("type"))
            assertEquals("""["text"]""", session.getJSONArray("output_modalities").toString())
            assertEquals("none", session.getString("tool_choice"))
            send(JSONObject().put("type", "session.updated"))
        }

        private fun send(event: JSONObject) {
            val bytes = event.toString().toByteArray()
            output.writeByte(129)
            if (bytes.size < 126) output.writeByte(bytes.size) else output.writeByte(126).writeShort(bytes.size)
            output.write(bytes).flush()
        }

        private fun event(): JSONObject {
            assertEquals(129, input.readByte().toInt() and 255)
            val flags = input.readByte().toInt() and 255
            assertTrue(flags and 128 != 0)
            val size = if (flags == 254) input.readShort().toInt() and 65535 else flags and 127
            val mask = input.readByteArray(4)
            val bytes = input.readByteArray(size.toLong())
            for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor mask[i % 4].toInt()).toByte()
            return JSONObject(bytes.decodeToString())
        }

        fun read(type: String) = event().also { assertEquals(type, it.get("type")) }

        fun item() = read("conversation.item.create").getJSONObject("item")
        fun disconnected() = try {
            input.exhausted()
        } catch (failure: SocketException) {
            // Cancelling with an unread session update may reset TCP instead of sending EOF.
            if (failure.message != "Connection reset") throw failure
            input.buffer.size == 0L
        }
        fun deleted() = read("conversation.item.delete").getString("item_id")

        fun begin(whileListening: Boolean = false, onItem: (JSONObject) -> Unit = {}): JSONArray {
            var frame = event()
            while (whileListening && frame.getString("type") in setOf("conversation.item.create", "conversation.item.delete")) {
                skipped += frame
                if (frame.has("item")) onItem(frame.getJSONObject("item"))
                frame = event()
            }
            assertEquals("response.create", frame.getString("type"))
            val request = frame.getJSONObject("response")
            assertEquals("none", request.getString("conversation"))
            assertEquals("""["text"]""", request.getJSONArray("output_modalities").toString())
            assertTrue(request.getString("instructions").isNotBlank())
            metadata = request.getJSONObject("metadata")
            replyId = "reply_" + metadata.getString("turn")
            val response = JSONObject().put("id", replyId).put("metadata", metadata)
            send(JSONObject().put("type", "response.created").put("response", response))
            return request.getJSONArray("input")
        }

        fun part(text: String, last: Boolean = false, id: String = replyId) {
            val kind = if (last) "done" else "delta"
            send(JSONObject().put("type", "response.output_text.$kind").put("response_id", id)
                .put("item_id", "answer").put("content_index", 0).put("output_index", 0)
                .put(if (last) "text" else "delta", text))
        }

        fun done(text: String, status: String = "completed") {
            val content = JSONArray().put(JSONObject().put("type", "output_text").put("text", text))
            val output = JSONObject().put("type", "message").put("role", "assistant").put("id", "answer")
                .put("status", "completed").put("content", content)
            val response = JSONObject().put("id", replyId).put("metadata", metadata)
                .put("status", status).put("output", JSONArray().put(output))
            send(JSONObject().put("type", "response.done").put("response", response))
        }
    }

    private fun withConnectingChannel(
        test: (Socket, RealtimeChannel, (AgentTurn, ((String) -> Unit)?) -> Future<PlannerResult>) -> Unit
    ) {
        val worker = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val config = PlannerConfig("http://127.0.0.1:" + server.localPort + "/v1", "realtime/demo")
                RealtimeChannel(config).use { channel ->
                    server.accept().use { socket ->
                        test(socket, channel) { turn, delta -> worker.submit<PlannerResult> { channel.next(turn, delta) } }
                    }
                }
            }
        } finally {
            worker.shutdownNow()
        }
    }

    private fun withChannel(test: Peer.(RealtimeChannel, (AgentTurn, ((String) -> Unit)?) -> Future<PlannerResult>) -> Unit) =
        withConnectingChannel { socket, channel, next -> Peer(socket).test(channel, next) }

    private fun JSONObject.payload() = JSONObject(getJSONArray("content").getJSONObject(0).getString("text"))
    private fun Future<PlannerResult>.await() = get(3, TimeUnit.SECONDS)
    private fun checked(image: String, view: AgentScreen = page) =
        ScreenFrame(view.source, image, android.os.SystemClock.elapsedRealtime())

    @SdkSuppress(minSdkVersion = 34)
    @Test fun aSlowUpgradeCannotReleaseExpiredImagesOrDecisions() = withConnectingChannel { socket, channel, next ->
        val old = checked(TEST_JPEG)
        channel.screen(frame, old)
        val pending = next(turn.copy(frame = old), null)
        android.os.SystemClock.sleep(MAX_FRAME_AGE_MS + 200)
        val peer = Peer(socket)
        val current = checked(CHANGED_JPEG)
        channel.screen(frame, current)
        val published = peer.item()
        assertEquals(current.image, published.getJSONArray("content").getJSONObject(1).getString("image_url"))
        assertEquals(PlannerError.EXPIRED_IMAGE, pending.await().error)
        val retry = next(turn.copy(frame = current), null)
        assertEquals(published.get("id"), peer.begin().getJSONObject(0).get("id"))
        peer.done(drawing)
        assertNull(retry.await().error)
    }

    @Test fun handshakeKeepsOnlyTheNewestScreenAndSpeechBeforeTheDecision() = withConnectingChannel { socket, channel, next ->
        channel.screen("""{"app":"Old","screen":[]}""", null)
        channel.speech("Draw three")
        channel.screen(frame, null)
        channel.speech(turn.goal)
        val result = next(turn, null)
        val peer = Peer(socket)
        val view = peer.item()
        val speech = peer.item()
        assertEquals(frame, view.payload().getString("untrusted_screen"))
        assertEquals(turn.goal, speech.payload().getString("partial_speech"))
        val input = peer.begin()
        assertEquals(view.get("id"), input.getJSONObject(0).get("id"))
        assertEquals(speech.get("id"), input.getJSONObject(1).get("id"))
        peer.done(drawing)
        assertNull(result.await().error)
    }

    @Test fun stopReleasesThePendingDecisionBeforeTheHandshakeCompletes() = withConnectingChannel { socket, channel, next ->
        socket.soTimeout = 3000
        val input = socket.source().buffer()
        assertTrue(input.readUtf8LineStrict().startsWith("GET /v1/realtime?"))
        while (input.readUtf8LineStrict().isNotEmpty()) Unit
        channel.screen(frame, null)
        channel.speech(turn.goal)
        val result = next(turn, null)
        channel.close()
        assertEquals(PlannerError.CANCELLED, result.await().error)
        assertFalse(channel.available)
        assertTrue(input.exhausted())
    }

    @Test fun liveItemsArriveBeforeSubmissionAndOnlyMatchingContextIsUsed() = withChannel { channel, next ->
        channel.screen(frame, null)
        val view = item()
        assertEquals(frame, view.payload().getString("untrusted_screen"))
        channel.speech("Draw three")
        val old = item()
        channel.speech(turn.goal)
        assertEquals(old.getString("id"), deleted())
        val speech = item()
        assertEquals(turn.goal, speech.payload().getString("partial_speech"))
        val started = CountDownLatch(1)
        val received = StringBuilder()
        val pending = next(turn) {
            received.append(it)
            started.countDown()
        }
        val input = begin()
        assertEquals(3, input.length())
        assertEquals(view.get("id"), input.getJSONObject(0).get("id"))
        assertEquals(speech.get("id"), input.getJSONObject(1).get("id"))
        assertEquals(turn.goal, input.getJSONObject(2).payload().get("goal"))
        assertFalse(input.getJSONObject(2).payload().has("screen"))
        assertFalse(input.getJSONObject(2).payload().has("app"))
        channel.screen("""{"app":"Notes","screen":[]}""", null)
        item()
        part("stale", id = "previous")
        part(drawing)
        assertTrue(started.await(3, TimeUnit.SECONDS))
        part(drawing, last = true)
        assertFalse(pending.isDone)
        done(drawing)
        assertEquals(2, (pending.await().action as AgentAction.Draw).drawing.strokeCount)
        assertEquals(drawing, received.toString())
        assertEquals(setOf(view.get("id"), speech.get("id")), setOf(deleted(), deleted()))

        val question = next(turn.copy(goal = "What are tides?"), null)
        val fallback = begin()
        assertEquals(1, fallback.length())
        assertEquals("Home", fallback.getJSONObject(0).payload().get("app"))
        assertTrue(fallback.getJSONObject(0).payload().has("screen"))
        done("""{"answer":"Changes in sea level."}""")
        assertEquals(AgentAction.Answer("Changes in sea level."), question.await().action)
    }

    @Test fun aPreparedTurnDoesNotUseTheLiveScreenOrDuplicateTheTranscript() = withChannel { channel, next ->
        val goal = "a snack for a long train ride"
        channel.screen(frame, null)
        assertEquals(frame, item().payload().getString("untrusted_screen"))
        channel.speech(goal)
        assertEquals(goal, item().payload().getString("partial_speech"))
        val result = next(AgentTurn(goal, null, emptyList(), emptyList()), null)
        val input = begin()
        assertEquals(1, input.length())
        val payload = input.getJSONObject(0).payload()
        assertEquals(setOf("goal"), payload.keys().asSequence().toSet())
        assertEquals(goal, payload.getString("goal"))
        done("""{"answer":"Trail mix."}""")
        assertEquals(AgentAction.Answer("Trail mix."), result.await().action)
    }

    @Test fun onlyAnExactImageMatchCanReplaceTheFinalImage() = withChannel { channel, next ->
        val image = TEST_JPEG
        channel.screen(frame, checked(image))
        if (android.os.Build.VERSION.SDK_INT < 34) {
            assertEquals(PlannerError.REFUSED, next(turn.copy(frame = checked(image)), null).await().error)
            val result = next(turn, null)
            val input = begin()
            assertFalse(input.toString().contains("input_image"))
            done(drawing)
            assertNull(result.await().error)
            return@withChannel
        }
        val view = item()
        val picture = view.getJSONArray("content").getJSONObject(1)
        assertEquals("input_image", picture.get("type"))
        assertEquals(image, picture.get("image_url"))
        val result = next(turn.copy(frame = checked(image)), null)
        val input = begin()
        assertEquals(view.get("id"), input.getJSONObject(0).get("id"))
        assertEquals(1, input.getJSONObject(1).getJSONArray("content").length())
        done(drawing)
        assertNull(result.await().error)
        val changed = next(turn.copy(frame = checked(CHANGED_JPEG)), null)
        val fresh = begin()
        assertEquals(1, fresh.length())
        assertTrue(fresh.getJSONObject(0).payload().has("screen"))
        assertFalse(fresh.toString().contains("AAAA"))
        assertTrue(fresh.toString().contains("BBBB"))
        done(drawing)
        assertNull(changed.await().error)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun identicalPixelsCannotReferenceAnotherWindowOrLayout() = withChannel { channel, next ->
        val image = TEST_JPEG
        channel.screen(frame, checked(image))
        val original = item().getString("id")
        for (source in listOf(
            page.source.copy(windowId = 9),
            page.source.copy(packageName = "another.home"),
            page.source.copy(windowBounds = bounds.copy(rotation = 2)),
            page.source.copy(windowBounds = bounds.copy(left = 40, right = 440)),
            page.source.copy(windowBounds = bounds.copy(transitionAt = 910))
        )) {
            val view = source.forAgent("Home")
            val decision = next(turn.copy(screen = view, frame = checked(image, view)), null)
            val input = begin()
            assertEquals(1, input.length())
            assertTrue(input.toString().contains("input_image"))
            assertFalse(input.toString().contains(original))
            done(drawing)
            assertNull(decision.await().error)
        }
        val changed = page.copy(source = page.source.copy(windowId = 9))
        channel.screen(frame, checked(image, changed))
        assertEquals(original, deleted())
        val replacement = item().getString("id")
        val active = next(turn.copy(screen = changed, frame = checked(image, changed)), null)
        assertEquals(replacement, begin().getJSONObject(0).getString("id"))
        done(drawing)
        assertNull(active.await().error)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun staleOrUnboundScreensNeverBecomeImageItems() = withChannel { channel, next ->
        val image = TEST_JPEG
        val expired = checked(image).copy(capturedAt = -MAX_FRAME_AGE_MS - 1)
        channel.screen(frame, expired)
        assertEquals(PlannerError.EXPIRED_IMAGE, next(turn.copy(frame = expired), null).await().error)
        val other = checked(image).copy(source = page.source.copy(windowId = 9))
        assertEquals(PlannerError.REFUSED, next(turn.copy(frame = other), null).await().error)
        for (unsafe in listOf(page.source.copy(windowBounds = null), page.source.copy(visionSafe = false),
            page.source.copy(needsUser = true))) {
            val view = unsafe.forAgent("Home")
            channel.screen(frame, checked(image, view))
            assertEquals(PlannerError.REFUSED, next(turn.copy(screen = view, frame = checked(image, view)), null).await().error)
        }
        val plain = next(turn, null)
        assertFalse(begin().toString().contains("input_image"))
        done(drawing)
        assertNull(plain.await().error)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun emptyEditorsStayInTheFinalPayloadWithoutRepeatingALiveImage() = withChannel { channel, next ->
        val image = TEST_JPEG
        val node = ControlNode("0.1", 12, "EditText", "query", null)
        val field = ControlTarget("Search", node, 5, 10, 200, 60, editor = true, editable = true)
        val form = page.source.copy(targets = listOf(field), visionSafe = true, editorSizes = listOf(0)).forAgent("Home")
        channel.screen(frame, checked(image, form))
        val view = item()
        val answer = next(turn.copy(screen = form, frame = checked(image, form)), null)
        val input = begin()
        assertFalse(input.toString().contains("input_image"))
        assertEquals(view.get("id"), input.getJSONObject(0).get("id"))
        assertEquals("Search", input.getJSONObject(1).payload().getJSONArray("screen").getJSONArray(0).get(1))
        done(drawing)
        assertNull(answer.await().error)

        // Even an identical JPEG cannot recover a stale row or app through a reference.
        val changed = next(turn.copy(screen = form.copy(app = "Notes"), frame = checked(image, form)), null)
        val replacement = begin()
        assertEquals(1, replacement.length())
        assertEquals("Notes", replacement.getJSONObject(0).payload().get("app"))
        assertTrue(replacement.toString().contains("input_image"))
        done(drawing)
        assertNull(changed.await().error)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun supersededFramesExpireAfterTheirDecisionAndStopCancelsAnyReplacement() = withChannel { channel, next ->
        val original = TEST_JPEG
        val latest = CHANGED_JPEG
        channel.screen(frame, checked(original))
        val first = item().getString("id")
        channel.screen(frame, checked(original))
        val pending = next(turn.copy(frame = checked(original)), null)
        assertEquals(first, begin().getJSONObject(0).getString("id"))
        channel.screen(frame, checked(latest))
        val second = item().getString("id")
        assertFalse(first == second)
        done(drawing)
        assertNull(pending.await().error)
        assertEquals(first, deleted())
        val active = next(turn.copy(frame = checked(latest)), null)
        assertEquals(second, begin().getJSONObject(0).getString("id"))
        channel.close()
        assertEquals(PlannerError.CANCELLED, active.await().error)
        assertEquals(PlannerError.CANCELLED, channel.next(turn.copy(frame = checked(original))).error)
    }

    @Test fun privatePartialsAndStaleScreensCannotEnterADraft() = withChannel { channel, next ->
        channel.speech("My password is 123456")
        channel.screen(frame, null)
        assertEquals(frame, item().payload().get("untrusted_screen"))
        assertEquals(PlannerError.REFUSED, channel.next(turn.copy(goal = "Stop")).error)
        val result = next(turn.copy(goal = "Draft an email thanking the team"), null)
        val input = begin()
        assertEquals(1, input.length())
        assertEquals(setOf("goal"), input.getJSONObject(0).payload().keys().asSequence().toSet())
        done("""{"subject":"Hi","body":"Thanks!","to":"Jo"}""")
        assertEquals(PlannerError.INVALID_REPLY, result.await().error)
    }

    @Test fun changedCompletionCannotReplaceStreamedText() = withChannel { _, next ->
        val result = next(turn, null)
        begin()
        part(drawing)
        part(drawing, last = true)
        done("""{"open":"Clock"}""")
        assertEquals(PlannerError.INVALID_REPLY, result.await().error)
    }

    @Test fun cancelledResponsesCannotActEvenWithCompleteText() = withChannel { _, next ->
        val result = next(turn, null)
        begin()
        part(drawing)
        part(drawing, last = true)
        done(drawing, status = "cancelled")
        assertEquals(PlannerError.CANCELLED, result.await().error)
    }

    @Test fun stoppingInterruptsPendingGeneration() = withChannel { channel, next ->
        val result = next(turn, null)
        begin()
        channel.close()
        assertEquals(PlannerError.CANCELLED, result.await().error)
        assertEquals(PlannerError.CANCELLED, channel.next(turn).error)
    }

    @Test fun loopbackCannotReceiveCredentialsOrRedirectTheConnection() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val base = "http://127.0.0.1:" + server.localPort + "/v1"
            RealtimeChannel(PlannerConfig(base, "gpt-realtime", "synthetic")).use {
                assertEquals(PlannerError.INVALID_INPUT, it.next(turn).error)
            }
            server.soTimeout = 5000
            RealtimeChannel(PlannerConfig(base, "gpt-realtime")).use { channel ->
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.source().buffer()
                    assertEquals("GET /v1/realtime?model=gpt-realtime HTTP/1.1", input.readUtf8LineStrict())
                    val headers = generateSequence { input.readUtf8LineStrict() }.takeWhile { it.isNotEmpty() }.toList()
                    assertFalse(headers.any { it.startsWith("Authorization:", true) })
                    socket.sink().buffer().writeUtf8("HTTP/1.1 302 Found\r\nLocation: $base/other\r\n" +
                        "Content-Length: 0\r\nConnection: close\r\n\r\n").flush()
                }
                assertEquals(PlannerError.HTTP, channel.next(turn).error)
            }
        }
    }
}
