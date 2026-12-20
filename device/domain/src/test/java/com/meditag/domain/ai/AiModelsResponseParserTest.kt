package com.meditag.domain.ai

import com.meditag.domain.model.AiModelInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelsResponseParserTest {

    @Test
    fun `parses dashscope native models with vision metadata context and max output`() {
        val body = """
            {
              "request_id": "req-1",
              "output": {
                "total": 3,
                "page_no": 1,
                "page_size": 100,
                "models": [
                  {
                    "model": "qwen-vl-max",
                    "name": "Qwen-VL-Max",
                    "description": "Vision language model",
                    "capabilities": ["VU", "TG"],
                    "inference_metadata": { "request_modality": ["Text", "Image"], "response_modality": ["Text"] },
                    "model_info": { "context_window": 131072, "max_output_tokens": 8192 }
                  },
                  {
                    "model": "qwen3-max",
                    "name": "Qwen3-Max",
                    "capabilities": ["TG", "Reasoning"],
                    "inference_metadata": { "request_modality": ["Text"] },
                    "model_info": { "context_window": 262144, "max_output_tokens": 16384 }
                  },
                  {
                    "model": "qwen4-max",
                    "capabilities": ["TG"],
                    "inference_metadata": { "request_modality": ["Image", "Text"] }
                  },
                  {
                    "model": "qwen-image-3.0",
                    "capabilities": ["IG"],
                    "inference_metadata": { "request_modality": ["Text", "Image"], "response_modality": ["Image"] }
                  }
                ]
              }
            }
        """.trimIndent()

        val models = AiModelsResponseParser.parseDashScope(body)!!

        assertEquals(4, models.size)
        val vl = models[0]
        assertEquals("qwen-vl-max", vl.id)
        assertEquals("Qwen-VL-Max", vl.name)
        assertEquals(131072, vl.contextWindow)
        assertEquals(8192, vl.maxOutputTokens)
        assertTrue(vl.supportsVision)
        assertFalse(vl.supportsReasoning)
        assertEquals(AiModelInfo.SOURCE_DASHSCOPE, vl.source)
        assertFalse("纯文本模型不应标成视觉模型", models[1].supportsVision)
        assertTrue(models[1].supportsReasoning)
        assertEquals(262144, models[1].contextWindow)
        assertTrue("request_modality 含 Image 且输出含文本（未标注输出时按对话）也视为支持图像", models[2].supportsVision)
        assertNull(models[2].contextWindow)
        assertFalse("纯生图模型（输出仅 Image）不应标成视觉理解模型", models[3].supportsVision)
    }

    @Test
    fun `duplicate dashscope ids are collapsed and malformed entries skipped`() {
        val body = """
            {"output":{"models":[
              {"model":"qwen-vl-max","capabilities":["VU"]},
              {"model":"qwen-vl-max","capabilities":["VU"]},
              {"name":"无 id"},
              "not-an-object"
            ]}}
        """.trimIndent()

        val models = AiModelsResponseParser.parseDashScope(body)!!

        assertEquals(1, models.size)
        assertEquals("qwen-vl-max", models[0].id)
    }

    @Test
    fun `non dashscope bodies return null so caller can fall back`() {
        assertNull(AiModelsResponseParser.parseDashScope("not json"))
        assertNull(AiModelsResponseParser.parseDashScope("""{"data":[{"id":"qwen-vl-max"}]}"""))
        assertNull(AiModelsResponseParser.parseDashScope("""{"output":{}}"""))
    }

    @Test
    fun `parses openai compatible model list with vision heuristic`() {
        val body = """
            {"object":"list","data":[
              {"id":"qwen-vl-max","object":"model","owned_by":"system"},
              {"id":"qwen3-max","object":"model","owned_by":"system"},
              {"id":"gpt-4o-mini","object":"model","owned_by":"openai"},
              {"id":"qwen-vl-max","object":"model"}
            ]}
        """.trimIndent()

        val models = AiModelsResponseParser.parseOpenAi(body)!!

        assertEquals(listOf("qwen-vl-max", "qwen3-max", "gpt-4o-mini"), models.map { it.id })
        assertTrue(models[0].supportsVision)
        assertFalse(models[1].supportsVision)
        assertTrue(models[2].supportsVision)
        assertEquals(AiModelInfo.SOURCE_OPENAI, models[0].source)
        assertNull(models[0].contextWindow)
    }

    @Test
    fun `openai parser rejects unrelated json`() {
        assertNull(AiModelsResponseParser.parseOpenAi("nope"))
        assertNull(AiModelsResponseParser.parseOpenAi("""{"output":{"models":[]}}"""))
    }

    @Test
    fun `extracts readable upstream error message from both formats`() {
        assertEquals(
            "Invalid API-key provided.",
            AiModelsResponseParser.errorMessage("""{"error":{"message":"Invalid API-key provided."}}"""),
        )
        assertEquals(
            "Model not exist.",
            AiModelsResponseParser.errorMessage("""{"code":"InvalidParameter","message":"Model not exist."}"""),
        )
        assertNull(AiModelsResponseParser.errorMessage("""{"status":"ok"}"""))
        assertNull(AiModelsResponseParser.errorMessage("not json"))
    }
}
