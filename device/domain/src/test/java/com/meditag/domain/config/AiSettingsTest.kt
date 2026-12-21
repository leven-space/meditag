package com.meditag.domain.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSettingsTest {

    @Test
    fun `default settings are not configured and use OpenAI compatible DashScope endpoint`() {
        val settings = AiSettings()

        assertFalse(settings.isConfigured)
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            settings.chatEndpoint(),
        )
    }

    @Test
    fun `configured settings append chat completions suffix once`() {
        val settings = AiSettings(
            apiKey = "sk-test",
            baseUrl = "https://api.example.com/v1/",
            model = "my-vl-model",
        )

        assertTrue(settings.isConfigured)
        assertEquals("https://api.example.com/v1/chat/completions", settings.chatEndpoint())
    }

    @Test
    fun `full endpoint is used as is without duplicating suffix`() {
        val settings = AiSettings(
            apiKey = "sk-test",
            baseUrl = "https://api.example.com/v1/chat/completions",
        )

        assertEquals("https://api.example.com/v1/chat/completions", settings.chatEndpoint())
    }

    @Test
    fun `invalid base urls are rejected`() {
        assertNull(AiSettings.normalizeBaseUrl(""))
        assertNull(AiSettings.normalizeBaseUrl("ftp://example.com/v1"))
        assertNull(AiSettings.normalizeBaseUrl("api.example.com/v1"))
        assertNull(AiSettings.normalizeBaseUrl("https://example.com/v1?x=1"))
        assertNull(AiSettings.normalizeBaseUrl("https://example.com/v1#frag"))
        assertNull(AiSettings.normalizeBaseUrl("https://user:pass@example.com/v1"))
        assertNull(AiSettings.normalizeBaseUrl("https://exa mple.com/v1"))
        assertNull(AiSettings(apiKey = "k", baseUrl = "not-a-url").chatEndpoint())
    }

    @Test
    fun `normalize trims whitespace and trailing slashes`() {
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1",
            AiSettings.normalizeBaseUrl("  https://dashscope.aliyuncs.com/compatible-mode/v1/  "),
        )
    }

    @Test
    fun `trimmed clears key and model whitespace and keeps host path case`() {
        val trimmed = AiSettings(apiKey = "  sk-1  ", baseUrl = " HTTP://LocalHost:8000/v1 ", model = " m ")
            .trimmed()

        assertEquals("sk-1", trimmed.apiKey)
        assertEquals("m", trimmed.model)
        assertEquals("HTTP://LocalHost:8000/v1", trimmed.baseUrl)
    }

    @Test
    fun `defaults use deterministic temperature zero and 32768 max tokens`() {
        val settings = AiSettings()

        assertEquals(0f, settings.temperature, 0.0001f)
        assertEquals(32768, settings.maxTokens)
    }

    @Test
    fun `trimmed sanitizes out of range generation parameters`() {
        val tooHot = AiSettings(temperature = 9f, maxTokens = 0).trimmed()
        assertEquals(0f, tooHot.temperature, 0.0001f)
        assertEquals(32768, tooHot.maxTokens)

        val negative = AiSettings(temperature = -1f, maxTokens = 999_999).trimmed()
        assertEquals(0f, negative.temperature, 0.0001f)
        assertEquals(32768, negative.maxTokens)

        val nan = AiSettings(temperature = Float.NaN).trimmed()
        assertEquals(0f, nan.temperature, 0.0001f)

        val custom = AiSettings(temperature = 0.7f, maxTokens = 4096).trimmed()
        assertEquals(0.7f, custom.temperature, 0.0001f)
        assertEquals(4096, custom.maxTokens)
    }

    @Test
    fun `qwen4 default enables thinking and flags qwen4 models`() {
        val settings = AiSettings()

        assertEquals("qwen4-max", settings.model)
        assertEquals(true, settings.enableThinking)
        assertEquals(true, settings.isQwen4)
        assertEquals(32768, settings.maxTokens)
        assertEquals(false, AiSettings(model = "qwen3-vl-plus").isQwen4)
        assertEquals(true, setOf("qwen-vl-max", "qwen3-vl-plus", "qwen-vl-plus")
            .all { it in AiSettings.LEGACY_DEFAULT_MODELS })
    }

    @Test
    fun `trimmed preserves thinking switch`() {
        assertEquals(false, AiSettings(enableThinking = false).trimmed().enableThinking)
        assertEquals(true, AiSettings(enableThinking = true).trimmed().enableThinking)
    }

    @Test
    fun `dashscope compatible flag only applies to compatible mode endpoints`() {
        assertTrue(AiSettings().isDashScopeCompatible)
        assertTrue(
            AiSettings(baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions")
                .isDashScopeCompatible,
        )
        assertFalse(AiSettings(baseUrl = "https://a.example/v1").isDashScopeCompatible)
        assertFalse(AiSettings(baseUrl = "not a url").isDashScopeCompatible)
    }

    @Test
    fun `dashscope models endpoint is derived from compatible mode base url`() {
        val dash = AiSettings(baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1")
        val workspace = AiSettings(
            baseUrl = "https://llm-abc123.cn-beijing.maas.aliyuncs.com/compatible-mode/v1",
        )

        assertEquals("https://dashscope.aliyuncs.com/api/v1/models", dash.dashScopeModelsEndpoint())
        assertEquals(
            "https://llm-abc123.cn-beijing.maas.aliyuncs.com/api/v1/models",
            workspace.dashScopeModelsEndpoint(),
        )
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/models",
            dash.openAiModelsEndpoint(),
        )
    }

    @Test
    fun `full chat completions url still derives both model endpoints`() {
        val settings = AiSettings(
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        )

        assertEquals("https://dashscope.aliyuncs.com/api/v1/models", settings.dashScopeModelsEndpoint())
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/models",
            settings.openAiModelsEndpoint(),
        )
    }

    @Test
    fun `generic openai compatible base url only has the models endpoint`() {
        val settings = AiSettings(baseUrl = "https://api.example.com/v1")

        assertNull(settings.dashScopeModelsEndpoint())
        assertEquals("https://api.example.com/v1/models", settings.openAiModelsEndpoint())
        assertNull(AiSettings(baseUrl = "not-a-url").openAiModelsEndpoint())
    }

    @Test
    fun `dashscope websocket host is derived from base url host`() {
        assertEquals("dashscope.aliyuncs.com", AiSettings().dashScopeHost())
        assertEquals(
            "llm-abc123.cn-beijing.maas.aliyuncs.com",
            AiSettings(baseUrl = "https://llm-abc123.cn-beijing.maas.aliyuncs.com/compatible-mode/v1")
                .dashScopeHost(),
        )
        assertEquals(
            "dashscope.aliyuncs.com",
            AiSettings(baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions")
                .dashScopeHost(),
        )
        assertNull(AiSettings(baseUrl = "not-a-url").dashScopeHost())
    }
}
