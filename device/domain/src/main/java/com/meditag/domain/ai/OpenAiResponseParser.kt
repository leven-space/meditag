package com.meditag.domain.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * OpenAI 兼容 Chat Completions 响应信封解析（纯 JVM，可单测）：
 * 取 `choices[0].message.content`，兼容字符串或 `[{type:"text", text:"..."}]` 数组两种形态。
 * 只负责取正文；字段级解析交给 [RecognitionResponseParser]。
 */
object OpenAiResponseParser {

    /** 返回助手消息正文；响应结构不合法或正文为空返回 null。 */
    fun extractAssistantContent(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val choices = root["choices"] as? JsonArray ?: return null
        val message = (choices.firstOrNull() as? JsonObject)?.get("message") as? JsonObject ?: return null
        val content = when (val raw = message["content"]) {
            is JsonPrimitive -> raw.contentOrNull
            is JsonArray -> raw.mapNotNull { element ->
                when (element) {
                    is JsonPrimitive -> element.contentOrNull
                    is JsonObject -> (element["text"] as? JsonPrimitive)?.contentOrNull
                    else -> null
                }
            }.joinToString("")
            else -> null
        }
        return content?.takeIf { it.isNotBlank() }
    }

    /** 提取上游错误信息（只用于本机日志/排查，不向老人展示原始内容）。 */
    fun extractErrorMessage(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val error = root["error"] as? JsonObject ?: return null
        return (error["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}
