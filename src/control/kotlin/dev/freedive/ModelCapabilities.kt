package dev.freedive

internal enum class ImageSupport { SUPPORTED, UNSUPPORTED, UNKNOWN }
internal enum class ResponsesMode { STREAM, JSON }

// The API key and subscription routes use the same output contract but different request options.
internal fun ModelProvider.responsesMode(model: String): ResponsesMode? = when (this) {
    ModelProvider.CHATGPT -> ResponsesMode.STREAM
    ModelProvider.OPENAI -> when (model) {
        "gpt-5.2-pro", "gpt-5.2-pro-2025-12-11", "gpt-5.4-pro", "gpt-5.4-pro-2026-03-05",
        "gpt-5.3-codex" -> ResponsesMode.STREAM
        "gpt-5.5-pro", "gpt-5.5-pro-2026-04-23" -> ResponsesMode.JSON
        else -> null
    }
    else -> null
}

internal fun imageInput(modalities: Collection<String>) = when {
    "image" in modalities -> ImageSupport.SUPPORTED
    modalities.any { it.isNotBlank() } -> ImageSupport.UNSUPPORTED
    else -> ImageSupport.UNKNOWN
}

private val datedSnapshot = Regex("""-\d{4}-\d{2}-\d{2}$""")
private val realtimeConversation = Regex("""gpt-realtime(?:-mini|-1\.5|-2(?:\.1(?:-mini)?)?)?""")
private val responsesOnly = Regex("""(?:gpt-5(?:\.\d+)?-(?:pro|codex)|o[13]-pro)(?:-.*)?""", RegexOption.IGNORE_CASE)
private val dedicatedEndpoint = Regex(
    """(?:gpt-live|gpt-image|dall-e|sora|whisper|tts|gpt-4o(?:-mini)?-transcribe|gpt-4o-mini-tts|""" +
        """gpt-4o(?:-mini)?-realtime|text-embedding|(?:omni|text)-moderation|computer-use-preview)(?:-.*)?""",
    RegexOption.IGNORE_CASE
)

internal fun ModelProvider.isRealtime(model: String): Boolean {
    if (this == ModelProvider.CUSTOM && model.startsWith("realtime/")) {
        return model.removePrefix("realtime/").validModelId()
    }
    return (this == ModelProvider.OPENAI || this == ModelProvider.CUSTOM) &&
        realtimeConversation.matches(model.replace(datedSnapshot, ""))
}

// Dedicated audio, video and image endpoints cannot return a planner decision.
internal fun ModelProvider.acceptsPlanner(id: String, allowRealtime: Boolean = true): Boolean {
    if (this == ModelProvider.GEMINI) {
        val name = id.lowercase().removePrefix("models/")
        val family = name.substringBefore('-')
        if (family in setOf("imagen", "veo", "lyria", "embedding") || name.startsWith("text-embedding-")) return false
        val parts = name.split('-')
        return "live" !in parts && !(family == "gemini" &&
            ("embedding" in parts || "tts" in parts || "-native-audio" in name))
    }
    if (this != ModelProvider.OPENAI && this != ModelProvider.CHATGPT) return true
    if (id.startsWith("gpt-realtime", ignoreCase = true)) return allowRealtime && isRealtime(id)
    if (this == ModelProvider.OPENAI && responsesOnly.matches(id)) return responsesMode(id) != null
    return !dedicatedEndpoint.matches(id)
}

private val openAiTextOnly = Regex(
    """(?:gpt-3\.5-turbo(?:-.*)?|gpt-4(?:-32k)?(?:-\d{4})?|o1-(?:mini|preview)|o3-mini|""" +
        """gpt-audio(?:-mini)?|gpt-4o(?:-mini)?-audio-preview)"""
)
private val openAiVisual = Regex(
    """(?:gpt-4o(?:-mini)?|gpt-4\.1(?:-mini|-nano)?|gpt-5(?:\.4)?(?:-mini|-nano)?|gpt-5\.[1256]|""" +
        """gpt-5\.6-(?:luna|sol|terra)|gpt-6-(?:luna|sol|astra)|gpt-6\.1-terra|gpt-6\.[12]-sol|""" +
        """gpt-6\.[23]-astra|o3|o4-mini)"""
)
private val geminiVisual = Regex("""gemini-(?:[23](?:\.\d)?-(?:flash(?:-lite)?|pro)(?:-preview)?|4-(?:carbon|neon|hydrogen))""")
private val claudeVisual = Regex("""claude-(?:3(?:-[57])?-(?:haiku|sonnet|opus)|(?:haiku|sonnet|opus|fable)-[45])(?:-\d+|-latest)*""")

internal fun ModelProvider.imageSupport(model: String, catalog: ImageSupport): ImageSupport {
    if (this == ModelProvider.PHONE || !acceptsPlanner(model)) return ImageSupport.UNSUPPORTED
    if (catalog != ImageSupport.UNKNOWN) return catalog
    val id = model.replace(datedSnapshot, "")
    return when (this) {
        ModelProvider.CHATGPT, ModelProvider.OPENAI -> when {
            openAiTextOnly.matches(id) -> ImageSupport.UNSUPPORTED
            openAiVisual.matches(id) || isRealtime(id) || ModelProvider.OPENAI.responsesMode(model) != null ->
                ImageSupport.SUPPORTED
            else -> ImageSupport.UNKNOWN
        }
        ModelProvider.ANTHROPIC -> when {
            id.startsWith("claude-1") || id.startsWith("claude-2") -> ImageSupport.UNSUPPORTED
            claudeVisual.matches(id) -> ImageSupport.SUPPORTED
            else -> ImageSupport.UNKNOWN
        }
        ModelProvider.GEMINI -> if (geminiVisual.matches(id.removePrefix("models/"))) {
            ImageSupport.SUPPORTED
        } else ImageSupport.UNKNOWN
        ModelProvider.DEEPSEEK -> when (id) {
            "deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp" -> ImageSupport.SUPPORTED
            "deepseek-v4-pro", "deepseek-chat", "deepseek-reasoner" -> ImageSupport.UNSUPPORTED
            else -> ImageSupport.UNKNOWN
        }
        else -> ImageSupport.UNKNOWN
    }
}
