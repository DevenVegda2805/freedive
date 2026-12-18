package dev.freedive

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

// Check availability again at use time. Never start a download or switch providers.
private suspend fun <T> withPhoneModel(block: suspend (GenerativeModel) -> T): T? {
    val model = Generation.getClient()
    return try {
        if (model.checkStatus() == FeatureStatus.AVAILABLE) block(model) else null
    } finally {
        model.close()
    }
}

internal fun phoneModelAvailable() = try {
    runBlocking { withTimeout(5000L) { withPhoneModel { true } == true } }
} catch (_: Exception) {
    false
}

internal fun phonePlan(job: Job, goal: String, labels: List<String>): PlannerResult {
    val messages = plannerMessages(goal, labels)
    val input = (0 until messages.length()).joinToString("\n") { messages.getJSONObject(it).getString("content") }
    val reply = try {
        runBlocking(job) {
            withPhoneModel { model ->
                model.generateContent(generateContentRequest(TextPart(input)) {
                    maxOutputTokens = PLANNER_MAX_TOKENS
                })
            }
        }
    } catch (_: Exception) {
        null
    } ?: return PlannerResult(error = PlannerError.PHONE_UNAVAILABLE)
    val candidate = reply.candidates.singleOrNull()
    if (candidate == null || candidate.finishReason != Candidate.FinishReason.STOP || candidate.functionCalls.isNotEmpty()) {
        return PlannerResult(error = PlannerError.INVALID_REPLY)
    }
    return phoneReply(candidate.text, goal, labels)
}

internal fun phoneReply(text: String, goal: String, labels: List<String>): PlannerResult = try {
    PlannerResult(parseSteps(text, goal, labels)).checkedFor(goal, labels)
} catch (_: Exception) {
    PlannerResult(error = PlannerError.INVALID_REPLY)
}
