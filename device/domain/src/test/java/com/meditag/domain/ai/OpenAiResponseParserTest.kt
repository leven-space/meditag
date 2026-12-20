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
}
