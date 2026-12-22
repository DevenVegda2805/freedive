package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCapabilitiesTest {
    @Test fun modelAdviceUsesKnownIdentifiersWithoutRatingAnEntireFamily() {
        assertEquals(ModelAdvice.ASTRA, ModelProvider.OPENAI.advice("gpt-6.3-astra"))
        assertEquals(ModelAdvice.TERRA, ModelProvider.OPENROUTER.advice("openai/gpt-6.1-terra"))
        assertEquals(ModelAdvice.SOL, ModelProvider.CHATGPT.advice("gpt-6.2-sol"))
        assertEquals(ModelAdvice.QWEN, ModelProvider.OLLAMA.advice("qwen3.5:4b"))
        assertEquals(ModelAdvice.QWEN, ModelProvider.CUSTOM.advice("Qwen3.5-4B"))
        assertEquals(ModelAdvice.UNRATED, ModelProvider.CUSTOM.advice("qwen3.5-40b"))
        assertEquals(ModelAdvice.UNRATED, ModelProvider.OPENROUTER.advice("other/gpt-6.3-astra"))
        assertEquals(ModelAdvice.UNRATED, ModelProvider.CUSTOM.advice("gpt-6.3-astra-copy"))
        assertEquals(ModelAdvice.UNRATED, ModelProvider.GEMINI.advice("gpt-6.3-astra"))
    }

    private val openai = ModelProvider.OPENAI
    private fun config(provider: ModelProvider, model: String) = PlannerConfig(
        provider.url.ifEmpty { "https://example.test/v1" }, model, "synthetic", provider = provider
    )

    @Test fun geminiLiveUsesANativeGeminiKeyAndKeepsTheChatModelSeparate() {
        val gemini = ModelProvider.GEMINI
        val chat = "gemini-2.5-flash"
        val native = config(gemini, chat)
        assertTrue(native.supportsLiveVideo)
        assertFalse(native.isRealtime)
        assertEquals(chat, native.model)
        assertEquals("${gemini.url}/chat/completions", native.endpoint.toString())
        assertFalse(config(ModelProvider.CUSTOM, chat).supportsLiveVideo)
        assertFalse(PlannerConfig(gemini.url, chat, provider = gemini).supportsLiveVideo)
        assertFalse(PlannerConfig(openai.url, chat, "example", provider = gemini).supportsLiveVideo)
        for (id in listOf("gemini-live-1", "models/gemini-live-1", "gemini-live-duplex-1", "gemini-4-live")) {
            assertFalse(id, gemini.acceptsPlanner(id))
            assertFalse(id, config(gemini, id).isValid)
            assertFalse(id, config(gemini, id).supportsLiveVideo)
        }
    }

    @Test fun dedicatedGoogleModelsAreNotChatPlanners() {
        val gemini = ModelProvider.GEMINI
        for (id in listOf("gemini-embedding-001", "models/text-embedding-004", "embedding-001",
            "gemini-2.5-flash-preview-tts", "models/gemini-3.8-flash-tts", "gemini-2.5-flash-native-audio-preview",
            "imagen-4.0-generate", "lyria-4", "veo-3.0-generate-preview")) {
            assertFalse(id, config(gemini, id).isValid)
            assertFalse(id, config(gemini, id).supportsLiveVideo)
            assertTrue(id, config(ModelProvider.CUSTOM, id).isValid)
        }
        assertTrue(config(gemini, "models/gemini-2.5-flash").isValid)
        assertTrue(config(gemini, "other-chat").isValid)
    }

    @Test fun imageRecognitionIsSpecificToTheSelectedProviderAndSnapshot() {
        for (id in listOf("gpt-4o", "gpt-4.1-mini", "gpt-5-mini-2025-08-07", "gpt-5.4-pro", "gpt-5.5-pro",
            "gpt-5.6-sol", "gpt-5.6", "gpt-6.3-astra", "gpt-realtime-2.1")) {
            assertEquals(id, ImageSupport.SUPPORTED, config(openai, id).imageSupport)
            assertEquals(id, ImageSupport.UNKNOWN, config(ModelProvider.CUSTOM, id).imageSupport)
        }
        for (id in listOf("gpt-4", "gpt-3.5-turbo", "o3-mini-2025-01-31", "gpt-audio")) {
            assertEquals(id, ImageSupport.UNSUPPORTED, config(openai, id).imageSupport)
        }
        for (id in listOf("deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp")) {
            assertEquals(id, ImageSupport.SUPPORTED, config(ModelProvider.DEEPSEEK, id).imageSupport)
        }
        assertEquals(ImageSupport.SUPPORTED, config(ModelProvider.ANTHROPIC, "claude-sonnet-4-5").imageSupport)
        assertEquals(ImageSupport.SUPPORTED, config(ModelProvider.GEMINI, "gemini-2.5-flash").imageSupport)
        assertEquals(ImageSupport.UNSUPPORTED, PlannerConfig.phone().imageSupport)
        assertEquals(ImageSupport.UNKNOWN, config(ModelProvider.OPENROUTER, "example/test").imageSupport)
        assertEquals(ImageSupport.UNKNOWN, config(openai, "gpt-5-not-listed").imageSupport)
    }

    @Test fun onlyVerifiedConversationIdsSelectTheOfficialRealtimeProtocol() {
        for (id in listOf("gpt-realtime", "gpt-realtime-1.5", "gpt-realtime-mini-2025-12-15",
            "gpt-realtime-2", "gpt-realtime-2.1", "gpt-realtime-2.1-mini")) {
            val realtime = config(openai, id)
            assertTrue(id, realtime.isRealtime)
            assertFalse(id, realtime.supportsLiveVideo)
        }
        for (id in listOf("gpt-live-1.2", "gpt-realtime-translate", "gpt-realtime-whisper", "gpt-realtime-other",
            "whisper-1", "tts-1", "gpt-4o-mini-transcribe", "text-embedding-3-small", "gpt-image-1")) {
            val dedicated = config(openai, id)
            assertFalse(id, dedicated.isValid)
            assertFalse(id, dedicated.isRealtime)
            assertFalse(id, dedicated.supportsLiveVideo)
        }
        assertTrue(config(openai, "gpt-5-mini").supportsLiveVideo)
        assertFalse(PlannerConfig(openai.url, "gpt-5-mini", provider = openai).supportsLiveVideo)
        assertFalse(config(ModelProvider.CUSTOM, "gpt-5-mini").supportsLiveVideo)
        assertTrue(config(ModelProvider.CUSTOM, "realtime/example").isRealtime)
        assertFalse(config(ModelProvider.CUSTOM, "realtime/").isRealtime)
        assertFalse(config(ModelProvider.OPENROUTER, "openai/gpt-realtime").isRealtime)
    }
}
