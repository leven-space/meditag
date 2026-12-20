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
}
