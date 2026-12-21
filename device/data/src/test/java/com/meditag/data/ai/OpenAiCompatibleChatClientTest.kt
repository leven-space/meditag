package com.meditag.data.ai

import com.meditag.domain.config.AiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OpenAiCompatibleChatClientTest {

    private val client = OpenAiCompatibleChatClient(OkHttpClient())
    private val settings = AiSettings(apiKey = "test-key", model = "qwen4-max")

    @Test
    fun `chat request uses multi-turn messages without json mode and disables thinking`() {
        val body = client.buildChatRequestBody(
            settings = settings,
            messages = listOf(
                ChatMessage("system", "sys"),
                ChatMessage("user", "问1"),
                ChatMessage("assistant", "答1"),
                ChatMessage("user", "问2"),
            ),
            maxTokens = 512,
            temperature = 0.2f,
            enableThinking = false,
        )

        val root = Json.parseToJsonElement(body) as JsonObject
        assertEquals("qwen4-max", root["model"]!!.jsonPrimitive.content)
        assertFalse("问答不强制 JSON 输出", root.containsKey("response_format"))
        assertEquals(512, root["max_tokens"]!!.jsonPrimitive.int)
        assertEquals(false, root["enable_thinking"]!!.jsonPrimitive.boolean)
        val messages = root["messages"] as JsonArray
        assertEquals(4, messages.size)
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            messages.map { (it as JsonObject)["role"]!!.jsonPrimitive.content },
        )
        assertEquals("问2", (messages.last() as JsonObject)["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun `non dashscope endpoint omits non standard enable_thinking field`() {
        val other = settings.copy(baseUrl = "https://example.com/v1")
        val body = client.buildChatRequestBody(other, listOf(ChatMessage("user", "hi")), 512, 0.2f, false)

        val root = Json.parseToJsonElement(body) as JsonObject
        assertFalse(root.containsKey("enable_thinking"))
        assertEquals("hi", ((root["messages"] as JsonArray).first() as JsonObject)["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun `stream flag only present when streaming chat requested`() {
        val plain = Json.parseToJsonElement(
            client.buildChatRequestBody(settings, listOf(ChatMessage("user", "hi")), 512, 0.2f, false),
        ) as JsonObject
        assertFalse("普通对话不带 stream 字段", plain.containsKey("stream"))

        val streaming = Json.parseToJsonElement(
            client.buildChatRequestBody(settings, listOf(ChatMessage("user", "hi")), 512, 0.2f, false, stream = true),
        ) as JsonObject
        assertEquals(true, streaming["stream"]!!.jsonPrimitive.boolean)
        assertEquals(false, streaming["enable_thinking"]!!.jsonPrimitive.boolean)
    }
}
