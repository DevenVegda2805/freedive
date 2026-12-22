package dev.freedive

import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.utf8Size
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_EVENT = 768 * 1024
private const val MAX_QUEUED = 2L * 1024 * 1024
private val realtimeReasoning = Regex("""gpt-realtime-2(?:\.1)?(?:-\d{4}-\d{2}-\d{2})?""")

internal fun minimalRealtimeReasoning(provider: ModelProvider, model: String) =
    provider == ModelProvider.OPENAI && realtimeReasoning.matches(model)

private fun textOnly() = JSONArray().put("text")

internal fun AgentScreen.liveContext(): String = JSONObject().put("app", app).put("screen", rows()).toString()

private fun userMessage(text: String, image: String?): JSONObject {
    val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", text))
    if (image != null) content.put(JSONObject().put("type", "input_image").put("image_url", image))
    return JSONObject().put("type", "message").put("role", "user").put("content", content)
}

// Keep at most one unsent screen and one unsent partial, even on a slow connection.
internal class RealtimeChannel(private val config: PlannerConfig) : WebSocketListener(), AutoCloseable {
    private class Item(val id: String, val text: String, val picture: ScreenFrame? = null)

    private val writer = ScheduledThreadPoolExecutor(1)
    private var socket: WebSocket? = null
    private var opened = false
    private var queued = false
    private var screen: Item? = null
    private var speech: Item? = null
    private var serial = 0
    private val sent = Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile private var stopped: PlannerError? = null
    val available get() = stopped == null
    private var listeningLoss: (() -> Unit)? = null
    @Volatile private var current: Exchange? = null

    init {
        if (!config.isValid || !config.isRealtime) stop(PlannerError.INVALID_INPUT)
        else {
            writer.schedule({ stop(PlannerError.TIMEOUT) }, 5, TimeUnit.MINUTES)
            writer.execute { connect() }
        }
    }

    private fun connect() {
        try {
            val base = requireNotNull(config.endpoint).toString().removeSuffix("/chat/completions")
            val url = base.toHttpUrl().newBuilder().addPathSegment("realtime")
                .addQueryParameter("model", config.model.removePrefix("realtime/")).build()
            val request = Request.Builder().url(url).apply {
                if (config.token.isNotEmpty()) header("Authorization", "Bearer " + config.token)
            }.build()
            val client = if (url.isHttps) http else http.newBuilder().proxy(Proxy.NO_PROXY).build()
            if (stopped != null) return
            PipTiming.mark("socket_start")
            val connection = client.newWebSocket(request, this)
            synchronized(this) {
                if (stopped != null) return connection.cancel()
                socket = connection
            }
            val audio = JSONObject().put("input", JSONObject().put("turn_detection", JSONObject.NULL))
            val session = JSONObject().put("type", "realtime").put("audio", audio)
                .put("output_modalities", textOnly()).put("tools", JSONArray()).put("tool_choice", "none")
            send(JSONObject().put("type", "session.update").put("session", session))
        } catch (_: Exception) {
            stop(PlannerError.NETWORK)
        }
    }

    @Synchronized fun screen(text: String, picture: ScreenFrame?) {
        if (stopped != null) return
        val previous = screen
        if (previous?.text == text && previous.picture?.image == picture?.image &&
            previous.picture?.source == picture?.source) {
            // Renew a pending observation without replaying an item already sent.
            if (previous.id !in sent && picture?.fresh() == true) {
                screen = Item(previous.id, text, picture)
                queue()
            }
            return
        }
        val checked = config.imageError(picture, picture?.source) == null
        screen = if (checked && text.length in 1..65_536) {
            Item("screen_" + ++serial, text, picture)
        } else null
        queue()
    }

    // A checked replacement may still reference an item that already reached the socket.
    @Synchronized fun discardPendingScreen() {
        val pending = screen ?: return
        if (pending.id !in sent) screen = null
    }

    @Synchronized fun speech(partial: String?) {
        if (stopped != null || speech?.text == partial) return
        speech = if (partial != null && validAgentGoal(partial) && !privateAnswer.containsMatchIn(partial) && !wantsEmailDraft(partial))
            Item("partial_" + ++serial, partial) else null
        queue()
    }

    @Synchronized fun onListeningLoss(callback: (() -> Unit)?) {
        if (stopped == null) listeningLoss = callback else callback?.invoke()
    }

    // Only unsent predictions can leave this connection reusable immediately.
    @Synchronized fun withdraw(turn: AgentTurn) {
        val exchange = current ?: return
        if (exchange.turn === turn && !exchange.submitted) {
            exchange.result.complete(PlannerResult(error = PlannerError.CANCELLED))
        }
    }

    fun next(
        turn: AgentTurn, delta: ((String) -> Unit)? = null, prediction: PreparedStep? = null
    ): PlannerResult {
        if (!turn.validGoal()) return PlannerResult(error = PlannerError.REFUSED)
        config.imageError(turn.frame, turn.screen?.source)?.let { return PlannerResult(error = it) }
        val exchange = synchronized(this) {
            stopped?.let { return PlannerResult(error = it) }
            if (prediction?.accepts(turn) == false) return PlannerResult(error = PlannerError.CANCELLED)
            if (current != null) return PlannerResult(error = PlannerError.INVALID_INPUT)
            Exchange((++serial).toString(), turn, delta).also {
                current = it
                queue()
            }
        }
        return try {
            val result = exchange.result.get(120L, TimeUnit.SECONDS)
            stopped?.let { PlannerResult(error = it) } ?: result
        } catch (_: TimeoutException) {
            stop(PlannerError.TIMEOUT)
            PlannerResult(error = PlannerError.TIMEOUT)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            close()
            PlannerResult(error = PlannerError.CANCELLED)
        } finally {
            synchronized(this) {
                current = null
                if (prediction == null || speech?.text == turn.goal) speech = null
                queue()
            }
        }
    }

    // OkHttp accepts writes before the handshake. Keep observations local until it succeeds.
    @Synchronized override fun onOpen(webSocket: WebSocket, response: Response) {
        if (stopped != null) return
        opened = true
        PipTiming.mark("socket_open")
        queue()
    }

    // The same worker sends session.update first, even when onOpen arrives during connect().
    private fun queue() {
        if (!opened || queued || stopped != null) return
        queued = true
        writer.execute {
            try {
                flush()
            } catch (failure: ProviderFailure) {
                stop(failure.reason)
            } catch (_: Exception) {
                stop(PlannerError.INVALID_INPUT)
            }
        }
    }

    private fun flush() {
        val frame: Item?
        val partial: Item?
        val exchange: Exchange?
        synchronized(this) {
            if (stopped != null) return
            queued = false
            if (screen?.let { it.id !in sent && it.picture?.fresh() == false } == true) screen = null
            frame = screen
            partial = speech
            exchange = current
        }
        // Keep an item alive while the server is using it in a response.
        val keep = setOfNotNull(frame?.id, partial?.id) + exchange?.references.orEmpty()
        for (id in sent - keep) {
            send(JSONObject().put("type", "conversation.item.delete").put("item_id", id))
            sent.remove(id)
        }
        for (item in listOfNotNull(frame, partial)) {
            if (item.id in sent) continue
            val key = if (item === frame) "untrusted_screen" else "partial_speech"
            val message = userMessage(JSONObject().put(key, item.text).toString(), item.picture?.image).put("id", item.id)
            val event = JSONObject().put("type", "conversation.item.create").put("item", message)
            send(event, item.picture, item = item)
        }
        if (exchange != null && !exchange.submitted && !exchange.result.isDone) {
            PipTiming.mark("prepare_request")
            val request = exchange.request(frame?.takeIf { it.id in sent }, partial?.takeIf { it.id in sent })
            val event = JSONObject().put("type", "response.create").put("response", request)
            if (!send(event, exchange.turn.frame, exchange)) {
                exchange.result.complete(PlannerResult(error = stopped ?: PlannerError.EXPIRED_IMAGE))
            }
        }
    }

    private fun send(
        event: JSONObject, picture: ScreenFrame? = null, exchange: Exchange? = null, item: Item? = null
    ): Boolean {
        val connection = socket ?: throw ProviderFailure(PlannerError.NETWORK)
        val json = event.toString()
        if (json.utf8Size() > MAX_EVENT) throw ProviderFailure(PlannerError.INPUT_LIMIT)
        if (connection.queueSize() > MAX_QUEUED) throw ProviderFailure(PlannerError.NETWORK)
        // Check after encoding. A refused socket write is terminal and cannot be retried.
        synchronized(this) {
            if (stopped != null || picture?.fresh() == false || exchange?.result?.isDone == true) return false
            if (item != null && item !== screen && item !== speech) return false
            if (exchange != null) {
                exchange.submitted = true
                PipTiming.mark("request_start")
            }
            if (!connection.send(json)) throw ProviderFailure(PlannerError.NETWORK)
            if (item != null) sent.add(item.id)
        }
        return true
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (stopped != null) return
        try {
            require(text.length <= MAX_EVENT)
            val event = checkedObject(text)
            when (event.get("type") as String) {
                "error" -> stop(errorCode(event.getJSONObject("error")))
                "response.created", "response.output_text.delta", "response.output_text.done", "response.done" ->
                    current?.receive(event)
            }
        } catch (failure: ProviderFailure) {
            stop(failure.reason)
        } catch (_: Exception) {
            stop(PlannerError.INVALID_REPLY)
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = stop(PlannerError.INVALID_REPLY)
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = stop(PlannerError.NETWORK)
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        stop(when {
            response != null -> providerError(response.code, null, account = false)
            t is SocketTimeoutException -> PlannerError.TIMEOUT
            else -> PlannerError.NETWORK
        })
    }

    override fun close() = stop(PlannerError.CANCELLED)

    private fun stop(error: PlannerError) {
        val notify = synchronized(this) {
            if (stopped != null) return
            stopped = error
            current?.result?.complete(PlannerResult(error = error))
            screen = null
            speech = null
            listeningLoss.also { listeningLoss = null }
        }
        writer.shutdownNow()
        // Closing TLS can write to the network. Stop has already released the caller.
        socket?.let { http.dispatcher.executorService.execute(it::cancel) }
        notify?.invoke()
    }

    private inner class Exchange(
        val id: String, val turn: AgentTurn, val delta: ((String) -> Unit)?
    ) {
        val result = CompletableFuture<PlannerResult>()
        val references = mutableSetOf<String>()
        @Volatile var submitted = false
        private var responseId: String? = null
        private var itemId: String? = null
        private val text = StringBuilder()
        private var ended = false

        // Opt in to exact current observations only. Never inherit the conversation implicitly.
        fun request(frame: Item?, partial: Item?): JSONObject {
            val messages = turn.messages(config.provider)
            val content = messages.getJSONObject(1).get("content")
            val body = if (content is JSONArray) content.getJSONObject(0).getString("text") else content as String
            val image = if (content is JSONArray) turn.frame?.image else null
            val input = JSONArray()
            fun reference(item: Item) {
                references.add(item.id)
                input.put(JSONObject().put("type", "item_reference").put("id", item.id))
            }
            val payload = JSONObject(body)
            if (frame != null && payload.has("screen") && frame.picture?.image == image &&
                (image == null || turn.screen?.canShareImage(frame.picture?.source) == true)) {
                val snapshot = JSONObject().put("app", payload.get("app")).put("screen", payload.get("screen"))
                if (frame.text == snapshot.toString()) {
                    reference(frame)
                    // The referenced observation already contains this exact list.
                    payload.remove("screen")
                    payload.remove("app")
                } else if (image != null && turn.screen?.source?.visionSafe == true &&
                    frame.text == turn.screen.liveContext()) {
                    // Live rows omit editors. Keep every final row and reference only the matching live item.
                    reference(frame)
                }
            }
            if (turn.screen != null && partial != null && partial.text == turn.goal && !turn.progressed && !wantsEmailDraft(turn.goal)) {
                reference(partial)
            }
            input.put(userMessage(payload.toString(), image?.takeUnless { frame?.id in references }))
            val instructions = messages.getJSONObject(0).getString("content")
            val response = JSONObject().put("conversation", "none").put("output_modalities", textOnly())
                .put("metadata", JSONObject().put("turn", id)).put("max_output_tokens", outputBudget(turn))
                .put("instructions", instructions).put("input", input)
            if (minimalRealtimeReasoning(config.provider, config.model)) {
                response.put("reasoning", JSONObject().put("effort", "minimal"))
            }
            return response
        }

        fun receive(event: JSONObject) {
            if (!submitted || result.isDone || current !== this || stopped != null) return
            when (event.get("type")) {
                "response.created" -> {
                    val response = event.getJSONObject("response")
                    if (response.optJSONObject("metadata")?.opt("turn") != id) return
                    require(responseId == null)
                    responseId = (response.get("id") as String).also { require(it.isNotEmpty()) }
                    PipTiming.mark("response_created")
                }
                "response.output_text.delta", "response.output_text.done" -> {
                    if (responseId == null || event.get("response_id") != responseId) return
                    require(!ended && event.get("output_index") == 0 && event.get("content_index") == 0)
                    val item = event.get("item_id") as String
                    require(item.isNotEmpty() && (itemId == null || itemId == item))
                    itemId = item
                    if (event.get("type") == "response.output_text.done") {
                        require(event.get("text") == text.toString())
                        ended = true
                    } else {
                        val part = event.get("delta") as String
                        require(text.length + part.length <= AGENT_REPLY_LIMIT)
                        text.append(part)
                        if (part.isNotEmpty()) delta?.invoke(part)
                    }
                }
                "response.done" -> {
                    val response = event.getJSONObject("response")
                    if (responseId == null || response.get("id") != responseId) return
                    require(response.getJSONObject("metadata").get("turn") == id)
                    val reply = complete(response)
                    PipTiming.mark("response_complete")
                    result.complete(reply)
                }
            }
        }

        private fun complete(response: JSONObject): PlannerResult {
            val details = response.optJSONObject("status_details")
            when (response.get("status")) {
                "cancelled" -> return PlannerResult(error = PlannerError.CANCELLED)
                "failed", "incomplete" -> return PlannerResult(error = errorCode(details?.optJSONObject("error") ?: details))
                "completed" -> require(response.isNull("status_details"))
                else -> throw ProviderFailure(PlannerError.INVALID_REPLY)
            }
            val output = response.getJSONArray("output")
            require(output.length() == 1)
            val item = output.getJSONObject(0)
            require(item.get("type") == "message" && item.get("role") == "assistant" && item.get("status") == "completed")
            require(itemId == null || item.get("id") == itemId)
            val parts = item.getJSONArray("content")
            require(parts.length() == 1)
            val part = parts.getJSONObject(0)
            require(part.get("type") == "output_text")
            val answer = part.get("text") as String
            require(itemId == null || ended && text.toString() == answer)
            val usage = response.optJSONObject("usage")?.usageCounts("input_tokens", "output_tokens")
            return try {
                parseAgentReply(answer, usage)
            } catch (_: Exception) {
                PlannerResult(error = PlannerError.INVALID_REPLY)
            }
        }
    }

    private companion object {
        val http by lazy {
            OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).pingInterval(15, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        }

        fun errorCode(error: JSONObject?): PlannerError {
            val code = error?.optString("code")?.takeIf { it.isNotEmpty() } ?: error?.optString("reason")
            return providerError(code?.toIntOrNull() ?: 200, code, account = false)
        }
    }
}
