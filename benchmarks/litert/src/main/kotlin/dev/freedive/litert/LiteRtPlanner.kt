package dev.freedive.litert

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.Role
import com.google.ai.edge.litertlm.SamplerConfig
import dev.freedive.Destination
import dev.freedive.DestinationPlanner
import dev.freedive.benchmarkDestinations
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal class LiteRtPlanner(private val engine: Engine) : DestinationPlanner {
    private val format = ResponseFormat.regex(benchmarkDestinations.joinToString("|") { it.name } + "|NONE")
    private val config = ConversationConfig(
        systemInstruction = Contents.of(
            "Classify the request to open one Android destination. Reply with exactly one of " +
                benchmarkDestinations.joinToString { it.name } +
                ", or NONE for negative, unclear, unsafe, multiple or unsupported requests."
        ),
        automaticToolCalling = false,
        enableResponseFormat = true,
        extraContext = mapOf("enable_thinking" to false),
        maxOutputToken = 12,
        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)
    )

    override fun suggest(request: String, isCancelled: () -> Boolean): Destination? {
        if (isCancelled() || request.isBlank() || request.length > 80) return null
        return engine.createConversation(config).use { conversation ->
            val messages = conversation.sendMessageAsync(request, responseFormat = format)
            readDestination(messages.map { it.replyText() }, isCancelled, conversation::cancelProcess)
        }
    }
}

internal class InvalidReply : Exception("Expected one destination or NONE")

internal fun Message.replyText(): String {
    if (role != Role.MODEL || toolCalls.isNotEmpty() || channels.isNotEmpty()) throw InvalidReply()
    return contents.contents.joinToString("") { (it as? Content.Text)?.text ?: throw InvalidReply() }
}

internal fun readDestination(
    messages: Flow<String>,
    isCancelled: () -> Boolean,
    cancelProcess: () -> Unit
): Destination? = runBlocking {
    if (isCancelled()) return@runBlocking null
    val inference = async {
        val text = StringBuilder()
        messages.collect { part ->
            if (part.length > 32 - text.length) throw InvalidReply()
            text.append(part)
        }
        val label = text.toString().trim(' ', '\r', '\n', '\t')
        if (label == "NONE") null else benchmarkDestinations.singleOrNull { it.name == label } ?: throw InvalidReply()
    }
    // Stop must work even while the first token is pending.
    val watcher = launch {
        while (!isCancelled()) delay(25)
        inference.cancel()
    }
    try {
        withTimeout(60_000) { inference.await() }.takeUnless { isCancelled() }
    } catch (error: CancellationException) {
        cancelProcess()
        inference.cancel()
        if (!isCancelled()) throw error
        null
    } finally {
        watcher.cancel()
    }
}
