package dev.freedive

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import java.net.SocketTimeoutException

internal data class ListedModel(val id: String, val name: String) {
    override fun toString() = name
}

internal fun chatGptCatalog(bytes: ByteArray): List<ListedModel> {
    val models = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true)).getJSONArray("models")
    require(models.length() <= 4096)
    return (0 until models.length()).mapNotNull { index ->
        val model = models.getJSONObject(index)
        if (model.optString("visibility") != "list") return@mapNotNull null
        val slug = model.get("slug") as String
        if (!slug.validModelId()) return@mapNotNull null
        ListedModel(slug, model.optString("display_name").takeIf { it.validModelId() } ?: slug)
    }.distinctBy { it.id }
}

// The stream can be much larger than the finished drawing. Buffer one line at a time.
private fun InputStream.events(readEvent: (String) -> Unit) {
    val line = ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    var total = 0
    fun finishLine() {
        val text = line.toByteArray().decodeToString(throwOnInvalidSequence = true)
        line.reset()
        if (text.startsWith("data:")) readEvent(text.substring(5).trim())
    }
    while (true) {
        val count = try {
            read(chunk)
        } catch (_: SocketTimeoutException) {
            throw ProviderFailure(PlannerError.TIMEOUT)
        } catch (_: IOException) {
            throw ProviderFailure(PlannerError.NETWORK)
        }
        if (count < 0) break
        total += count
        require(total <= 16 * 1024 * 1024)
        var start = 0
        for (index in 0 until count) {
            if (chunk[index] != '\n'.code.toByte()) continue
            line.write(chunk, start, index - start)
            require(line.size() <= 256 * 1024)
            finishLine()
            start = index + 1
        }
        line.write(chunk, start, count - start)
        require(line.size() <= 256 * 1024)
    }
    if (line.size() > 0) finishLine()
}

private fun JSONObject.error(): PlannerError {
    val response = optJSONObject("response") ?: this
    val detail = response.optJSONObject("error") ?: optJSONObject("error") ?:
        response.optJSONObject("incomplete_details") ?: response
    val code = detail.optString("code").ifEmpty { detail.optString("reason") }
    return providerError(200, code, account = true)
}

internal fun chatGptReply(
    bytes: ByteArray, goal: String, labels: List<String>, agent: Boolean = false
): PlannerResult = chatGptReply(bytes.inputStream(), goal, labels, agent)

// Only the completed response can authorize a preview. Never execute partial deltas.
internal fun chatGptReply(
    stream: InputStream, goal: String, labels: List<String>, agent: Boolean = false
): PlannerResult = try {
    var completed: JSONObject? = null
    var done = false
    stream.events { data ->
        require(!done)
        if (data == "[DONE]") {
            require(completed != null)
            done = true
            return@events
        }
        require(completed == null)
        val event = checkedObject(data)
        when (event.getString("type")) {
            "response.failed", "response.incomplete", "error" -> throw ProviderFailure(event.error())
            "response.refusal.delta", "response.refusal.done" -> throw ProviderFailure(PlannerError.PROVIDER_REFUSED)
            "response.completed" -> completed = event.getJSONObject("response")
        }
    }
    val response = requireNotNull(completed)
    if (!response.isNull("error")) throw ProviderFailure(response.error())
    require(response.getString("status") == "completed" && response.isNull("incomplete_details"))
    val output = response.getJSONArray("output")
    var answer: String? = null
    for (index in 0 until output.length()) {
        val item = output.getJSONObject(index)
        if (item.getString("type") == "reasoning") continue
        require(item.getString("type") == "message" && item.getString("role") == "assistant")
        require(item.getString("status") == "completed" && answer == null)
        val parts = item.getJSONArray("content")
        require(parts.length() == 1)
        val type = parts.getJSONObject(0).getString("type")
        if (type == "refusal") throw ProviderFailure(PlannerError.PROVIDER_REFUSED)
        require(type == "output_text")
        answer = parts.getJSONObject(0).get("text") as String
    }
    val usage = response.optJSONObject("usage")?.let {
        PlannerUsage(it.getInt("input_tokens"), it.getInt("output_tokens"))
    }
    if (agent) PlannerResult(usage = usage, action = parseAgentAction(requireNotNull(answer)))
    else PlannerResult(parseSteps(requireNotNull(answer), goal, labels), usage)
} catch (failure: ProviderFailure) {
    PlannerResult(error = failure.reason)
} catch (_: Exception) {
    PlannerResult(error = PlannerError.INVALID_REPLY)
}
