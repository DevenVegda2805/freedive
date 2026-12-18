package dev.freedive

import java.io.ByteArrayOutputStream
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
import kotlinx.coroutines.Job

internal const val PLANNER_MAX_TOKENS = 512
internal const val PLANNER_MAX_LABELS = 40
private const val MAX_CATALOG_BYTES = 4 * 1024 * 1024
private const val MAX_REPLY_BYTES = 64 * 1024
private const val TIMEOUT_MS = 30_000

internal enum class ModelProvider(val title: Int, val url: String = "") {
    PHONE(R.string.provider_phone),
    OPENAI(R.string.provider_openai, "https://api.openai.com/v1"),
    ANTHROPIC(R.string.provider_anthropic, "https://api.anthropic.com/v1"),
    GEMINI(R.string.provider_gemini, "https://generativelanguage.googleapis.com/v1beta/openai"),
    OPENROUTER(R.string.provider_openrouter, "https://openrouter.ai/api/v1"),
    DEEPSEEK(R.string.provider_deepseek, "https://api.deepseek.com"),
    OLLAMA(R.string.provider_ollama, "http://127.0.0.1:11434/v1"),
    LM_STUDIO(R.string.provider_lm_studio, "http://127.0.0.1:1234/v1"),
    CUSTOM(R.string.provider_custom)
}

internal val ModelProvider.requiresKey get() = url.startsWith("https://")

// Keep the bearer token out of generated string representations.
internal class PlannerConfig(
    val baseUrl: String,
    val model: String,
    val token: String = "",
    val noThinking: Boolean = false,
    val provider: ModelProvider = ModelProvider.CUSTOM
) {
    val phone get() = provider == ModelProvider.PHONE
    private val base = validatedBase()
    val modelsEndpoint = base?.let { URL("$it/models") }
    val endpoint = base?.takeIf { model.validModelId() }?.let { URL("$it/chat/completions") }
    val isValid get() = if (phone) baseUrl.isEmpty() && token.isEmpty() && model == PHONE_MODEL else endpoint != null

    private fun validatedBase(): String? {
        if (phone || provider.requiresKey && token.isBlank()) return null
        if (provider != ModelProvider.CUSTOM && baseUrl != provider.url) return null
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
        if (provider == ModelProvider.CUSTOM && !Regex("""(?:/[A-Za-z0-9._~-]+)*/v1/?""").matches(uri.rawPath)) return null
        if (uri.rawPath.split('/').any { it == "." || it == ".." }) return null
        return baseUrl.removeSuffix("/")
    }

    companion object {
        const val PHONE_MODEL = "Gemini Nano"
        fun phone() = PlannerConfig("", PHONE_MODEL, provider = ModelProvider.PHONE)
    }
}

internal fun String.validModelId() = isVisibleValue(200) && trim() == this

internal enum class PlannerError { INVALID_INPUT, REFUSED, CANCELLED, TIMEOUT, NETWORK, HTTP, INVALID_REPLY, PHONE_UNAVAILABLE }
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
    if (labels.any { controlLabel(it) == null } || !request.canShare(labels)) return PlannerError.REFUSED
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
    private val phoneJob = if (config.phone) Job() else null

    fun cancel() {
        if (stopped.compareAndSet(null, PlannerError.CANCELLED)) {
            phoneJob?.cancel()
            active.get()?.let { connection -> deadlines.execute { connection.disconnect() } }
        }
    }

    fun plan(goal: String, labels: List<String> = emptyList()): PlannerResult {
        stopped.get()?.let { return PlannerResult(error = it) }
        if (!started.compareAndSet(false, true) || !config.isValid || labels.size > PLANNER_MAX_LABELS) {
            return PlannerResult(error = PlannerError.INVALID_INPUT)
        }
        val shared = labels.toList()
        plannerInputError(goal, shared)?.let { return PlannerResult(error = it) }
        val timeout = deadline()
        val result = try {
            if (phoneJob != null) phonePlan(phoneJob, goal, shared)
            else request(requireNotNull(config.endpoint), goal, shared)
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

    private fun deadline() = deadlines.schedule({
        if (stopped.compareAndSet(null, PlannerError.TIMEOUT)) {
            phoneJob?.cancel()
            active.get()?.disconnect()
        }
    }, TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)

    fun listModels(): List<String> {
        val endpoint = config.modelsEndpoint ?: return emptyList()
        if (!started.compareAndSet(false, true) || stopped.get() != null) return emptyList()
        val timeout = deadline()
        return try {
            val connection = open(endpoint)
            if (config.provider == ModelProvider.ANTHROPIC) {
                connection.setRequestProperty("anthropic-version", "2023-06-01")
            }
            if (stopped.get() != null || connection.responseCode != 200) return emptyList()
            val reply = read(connection, MAX_CATALOG_BYTES) ?: return emptyList()
            if (stopped.get() != null) emptyList() else parseModelIds(reply, config.provider)
        } catch (_: IOException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        } finally {
            timeout.cancel(false)
            active.getAndSet(null)?.disconnect()
        }
    }

    private fun open(endpoint: URL): HttpURLConnection {
        val connection = if (endpoint.protocol == "http") endpoint.openConnection(Proxy.NO_PROXY)
            else endpoint.openConnection()
        return (connection as HttpURLConnection).apply {
            active.set(this)
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 8_000
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
            if (config.token.isNotEmpty()) setRequestProperty("Authorization", "Bearer ${config.token}")
        }
    }

    private fun read(connection: HttpURLConnection, limit: Int): ByteArray? {
        if (connection.contentLengthLong > limit) return null
        return connection.inputStream.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (stopped.get() == null) {
                val count = stream.read(chunk)
                if (count == -1) return@use buffer.toByteArray()
                if (buffer.size() + count > limit) return@use null
                buffer.write(chunk, 0, count)
            }
            null
        }
    }

    private fun request(endpoint: URL, goal: String, labels: List<String>): PlannerResult {
        val body = plannerBody(config.model, goal, labels, config.noThinking, config.provider)
        if (body.size > 24 * 1024) return PlannerResult(error = PlannerError.INVALID_INPUT)
        val connection = open(endpoint)
        with(connection) {
            requestMethod = "POST"
            doOutput = true
            setFixedLengthStreamingMode(body.size)
            setRequestProperty("Content-Type", "application/json")
            stopped.get()?.let { return PlannerResult(error = it) }
            outputStream.use {
                stopped.get()?.let { reason -> return PlannerResult(error = reason) }
                it.write(body)
            }
            if (responseCode != 200) return PlannerResult(error = PlannerError.HTTP)
        }
        val reply = read(connection, MAX_REPLY_BYTES) ?: return PlannerResult(error = PlannerError.INVALID_REPLY)
        return parsePlannerReply(reply, reply.size, goal, labels).checkedFor(goal, labels)
    }

    private companion object {
        val deadlines = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    }
}
