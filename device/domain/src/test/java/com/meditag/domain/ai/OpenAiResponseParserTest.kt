package com.meditag.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenAiResponseParserTest {

    @Test
    fun `extracts string content from first choice`() {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"{\"name\":{\"value\":\"药\",\"confidence\":0.9}}"}}]}
        """.trimIndent()

        assertEquals(
            "{\"name\":{\"value\":\"药\",\"confidence\":0.9}}",
            OpenAiResponseParser.extractAssistantContent(body),
        )
    }

    @Test
    fun `extracts text parts from array content`() {
        val body = """
            {"choices":[{"message":{"content":[{"type":"text","text":"{\"a\":"},{"type":"text","text":"1}"}]}}]}
        """.trimIndent()

        assertEquals("{\"a\":1}", OpenAiResponseParser.extractAssistantContent(body))
    }

    @Test
    fun `invalid or missing content returns null`() {
        assertNull(OpenAiResponseParser.extractAssistantContent("not json"))
        assertNull(OpenAiResponseParser.extractAssistantContent("{}"))
        assertNull(OpenAiResponseParser.extractAssistantContent("""{"choices":[]}"""))
        assertNull(OpenAiResponseParser.extractAssistantContent("""{"choices":[{"message":{"content":"  "}}]}"""))
    }

    @Test
    fun `extracts upstream error message`() {
        val body = """{"error":{"message":"Invalid API-key provided.","type":"invalid_request_error"}}"""

        assertEquals("Invalid API-key provided.", OpenAiResponseParser.extractErrorMessage(body))
    }

    @Test
    fun `falls back to reasoning content json for thinking models`() {
        val body = """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"","reasoning_content":"先看清包装…{\"name\":{\"value\":\"莲芝消炎滴丸\",\"confidence\":0.9}}"}}]}
        """.trimIndent()

        assertEquals(
            "{\"name\":{\"value\":\"莲芝消炎滴丸\",\"confidence\":0.9}}",
            OpenAiResponseParser.extractAssistantContent(body),
        )
    }

    @Test
    fun `falls back to choice text for legacy completions shape`() {
        val body = """{"choices":[{"text":"{\"name\":{\"value\":\"阿莫西林\",\"confidence\":0.8}}"}]}"""

        assertEquals(
            "{\"name\":{\"value\":\"阿莫西林\",\"confidence\":0.8}}",
            OpenAiResponseParser.extractAssistantContent(body),
        )
    }

    @Test
    fun `extracts stream delta content string or text parts`() {
        val stringChunk = """{"choices":[{"delta":{"role":"assistant","content":"每天一次"}}]}"""
        assertEquals("每天一次", OpenAiResponseParser.extractStreamDelta(stringChunk))

        val partsChunk = """{"choices":[{"delta":{"content":[{"type":"text","text":"每次"},{"type":"text","text":"一片。"}]}}]}"""
        assertEquals("每次一片。", OpenAiResponseParser.extractStreamDelta(partsChunk))
    }

    @Test
    fun `stream delta ignores role only finish or invalid chunks`() {
        assertNull(OpenAiResponseParser.extractStreamDelta("""{"choices":[{"delta":{"role":"assistant"}}]}"""))
        assertNull(OpenAiResponseParser.extractStreamDelta("""{"choices":[{"delta":{},"finish_reason":"stop"}]}"""))
        assertNull(OpenAiResponseParser.extractStreamDelta("not json"))
        assertNull(OpenAiResponseParser.extractStreamDelta("""{"choices":[]}"""))
    }

    @Test
    fun `envelope returns finish reason and content from one parse`() {
        val body = """
            {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"{\"name\":{\"value\":\"药\",\"confidence\":0.9}}"}}]}
        """.trimIndent()

        val envelope = OpenAiResponseParser.parseEnvelope(body)

        assertEquals("stop", envelope?.finishReason)
        assertEquals("{\"name\":{\"value\":\"药\",\"confidence\":0.9}}", envelope?.content)
        assertNull(OpenAiResponseParser.parseEnvelope("not json"))
    }

    @Test
    fun `stream chunk returns error finish reason and delta together`() {
        val errorChunk = OpenAiResponseParser.parseStreamChunk(
            """{"error":{"message":"Invalid API-key provided."}}""",
        )
        assertEquals("Invalid API-key provided.", errorChunk.error)
        assertNull(errorChunk.delta)

        val finalChunk = OpenAiResponseParser.parseStreamChunk(
            """{"choices":[{"delta":{"content":"最后一句"},"finish_reason":"stop"}]}""",
        )
        assertNull(finalChunk.error)
        assertEquals("stop", finalChunk.finishReason)
        assertEquals("最后一句", finalChunk.delta)

        val done = OpenAiResponseParser.parseStreamChunk("not json")
        assertNull(done.error)
        assertNull(done.finishReason)
        assertNull(done.delta)
    }

    @Test
    fun `diagnostics expose finish reason length and sanitize key like text`() {
        val body = """{"choices":[{"finish_reason":"length","message":{"content":""}}],"error":"sk-abcdef123456"}"""

        val diagnostics = OpenAiResponseParser.diagnostics(body)

        assertEquals("length", diagnostics.finishReason)
        assertEquals(0, diagnostics.contentLength)
        assertEquals(false, diagnostics.preview.contains("sk-abcdef123456"))
        assertEquals(true, diagnostics.preview.contains("sk-***"))
    }
}
