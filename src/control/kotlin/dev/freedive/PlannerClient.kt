package dev.freedive

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal const val PLANNER_MAX_TOKENS = 512
internal const val PLANNER_MAX_LABELS = 40
private const val MAX_REPLY_BYTES = 64 * 1024
private const val TIMEOUT_MS = 30_000

// Keep the bearer token out of generated string representations.
internal class PlannerConfig(
    val baseUrl: String,
    val model: String,
    val token: String = "",
    val noThinking: Boolean = false
) {
    internal val endpoint = endpoint()
    val isValid get() = endpoint != null

    private fun endpoint(): URL? {
        if (!model.isVisibleValue(200) || model.trim() != model) return null
        if (token.length > 4096 || !token.all { it in '!'..'~' }) return null
        if (baseUrl.length !in 1..512) return null
        val uri = try {
            URI(baseUrl)
        } catch (_: URISyntaxException) {
            return null
        }
        val host = uri.host ?: return null
        if (uri.scheme != "https" && !(uri.scheme == "http" && host == "127.0.0.1" && token.isEmpty())) return null
        if (uri.port != -1 && uri.port !in 1..65535) return null
        val authority = if (uri.port == -1) host else "$host:${uri.port}"
        if (uri.rawAuthority != authority || uri.rawQuery != null || uri.rawFragment != null) return null
        if (!Regex("""(?:/[A-Za-z0-9._~-]+)*/v1/?""").matches(uri.rawPath)) return null
        if (uri.rawPath.split('/').any { it == "." || it == ".." }) return null
        return URL(baseUrl.removeSuffix("/") + "/chat/completions")
    }
}

internal enum class PlannerError { INVALID_INPUT, REFUSED, CANCELLED, TIMEOUT, NETWORK, HTTP, INVALID_REPLY }
internal data class PlannerUsage(val promptTokens: Int, val completionTokens: Int)

internal class PlannerResult(
    val steps: List<ControlStep> = emptyList(),
    val usage: PlannerUsage? = null,
    val error: PlannerError? = null
)

private fun String.isVisibleValue(limit: Int): Boolean {
    if (length !in 1..limit || isBlank()) return false
    return codePoints().noneMatch { cp ->
        Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT.toInt() ||
            Character.getType(cp) == Character.SURROGATE.toInt() || cp == 0x2028 || cp == 0x2029
    }
}

internal fun plannerInputError(goal: String, labels: List<String>): PlannerError? {
    if (!goal.isVisibleValue(MAX_GOAL) || labels.size > PLANNER_MAX_LABELS) return PlannerError.INVALID_INPUT
    val unique = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
    if (labels.any { !it.isVisibleValue(MAX_LABEL) || it.trim() != it || !unique.add(it) }) {
        return PlannerError.INVALID_INPUT
    }
    val request = ParsedRequest(goal)
    if (request.command == Command.Stop) return PlannerError.INVALID_INPUT
    if (labels.any { controlLabel(it) == null } || !request.canShare(labels.isNotEmpty())) return PlannerError.REFUSED
    return null
}

internal fun validPlannerInput(goal: String, labels: List<String>) = plannerInputError(goal, labels) == null

internal fun plannerStep(
    fields: Map<String, String>, goal: String, labels: List<String>, later: ControlStep? = null
): ControlStep? {
    // A future screen can only add a target the user already named at this step.
    fun label(name: String) = fields[name]?.takeIf { candidate ->
        candidate in labels || when (later) {
            is ControlStep.Tap -> name == "tap" && !later.hold && candidate == later.label
            is ControlStep.Type -> name == "type" && candidate == later.label
            else -> false
        }
    }
    if (fields.size == 2) {
        val field = label("type") ?: return null
        val text = fields["text"]?.takeIf { it.isVisibleValue(MAX_ENTRY) } ?: return null
        if (!containsPlannerLiteral(goal, text)) return null
        return ControlStep.Type(field, text)
    }
    if (fields.size != 1) return null
    label("tap")?.let { return ControlStep.Tap(it) }
    label("point")?.let { return ControlStep.Point(it) }
    fields["scroll"]?.let { direction ->
        return ScrollDirection.entries.find { it.name.lowercase() == direction }?.let(ControlStep::Scroll)
    }
    fields["open"]?.let { id ->
        return Destination.entries.find { it.name == id }?.let(ControlStep::Open)
    }
    return null
}

// Each worker owns one request. Stop invalidates the result before closing the socket.
internal class PlannerClient(private val config: PlannerConfig) {
    private val started = AtomicBoolean()
    private val stopped = AtomicReference<PlannerError?>()
    private val active = AtomicReference<HttpURLConnection?>()

    fun cancel() {
        if (stopped.compareAndSet(null, PlannerError.CANCELLED)) {
            active.get()?.let { connection -> deadlines.execute { connection.disconnect() } }
        }
    }

    fun plan(goal: String, labels: List<String> = emptyList()): PlannerResult {
        stopped.get()?.let { return PlannerResult(error = it) }
        val endpoint = config.endpoint
        if (!started.compareAndSet(false, true) || endpoint == null || labels.size > PLANNER_MAX_LABELS) {
            return PlannerResult(error = PlannerError.INVALID_INPUT)
        }
        val shared = labels.toList()
        plannerInputError(goal, shared)?.let { return PlannerResult(error = it) }
        val timeout = deadlines.schedule({
            if (stopped.compareAndSet(null, PlannerError.TIMEOUT)) active.get()?.disconnect()
        }, TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        val result = try {
            request(endpoint, goal, shared)
        } catch (_: SocketTimeoutException) {
            PlannerResult(error = PlannerError.TIMEOUT)
        } catch (_: IOException) {
            PlannerResult(error = PlannerError.NETWORK)
        } catch (_: RuntimeException) {
            PlannerResult(error = PlannerError.NETWORK)
        } finally {
            timeout.cancel(false)
            active.getAndSet(null)?.disconnect()
        }
        return stopped.get()?.let { PlannerResult(error = it) } ?: result
    }

    private fun request(endpoint: URL, goal: String, labels: List<String>): PlannerResult {
        val body = plannerBody(config.model, goal, labels, config.noThinking)
        if (body.size > 24 * 1024) return PlannerResult(error = PlannerError.INVALID_INPUT)
        val connection = if (endpoint.protocol == "http") endpoint.openConnection(Proxy.NO_PROXY)
            else endpoint.openConnection()
        val reply = ByteArray(MAX_REPLY_BYTES + 1)
        var size = 0
        with(connection as HttpURLConnection) {
            active.set(this)
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 8_000
            readTimeout = TIMEOUT_MS
            requestMethod = "POST"
            doOutput = true
            setFixedLengthStreamingMode(body.size)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
            if (config.token.isNotEmpty()) setRequestProperty("Authorization", "Bearer ${config.token}")
            stopped.get()?.let { return PlannerResult(error = it) }
            outputStream.use {
                stopped.get()?.let { reason -> return PlannerResult(error = reason) }
                it.write(body)
            }
            if (responseCode != 200) return PlannerResult(error = PlannerError.HTTP)
            if (contentLengthLong > MAX_REPLY_BYTES) return PlannerResult(error = PlannerError.INVALID_REPLY)
            inputStream.use { stream ->
                while (size <= MAX_REPLY_BYTES) {
                    stopped.get()?.let { return PlannerResult(error = it) }
                    val count = stream.read(reply, size, reply.size - size)
                    if (count == -1) break
                    size += count
                }
            }
        }
        if (size > MAX_REPLY_BYTES) return PlannerResult(error = PlannerError.INVALID_REPLY)
        return parsePlannerReply(reply, size, goal, labels).checkedFor(goal, labels)
    }

    private companion object {
        val deadlines = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    }
}
