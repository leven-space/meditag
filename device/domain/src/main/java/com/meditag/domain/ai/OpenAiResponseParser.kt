package com.meditag.domain.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** OpenAI 响应诊断信息：只含状态码语义与正文长度/预览，绝不含密钥。 */
class OpenAiDiagnostics(
    val finishReason: String?,
    val contentLength: Int,
    /** 正文被截断后的预览（最多 300 字，已过滤疑似密钥）。 */
    val preview: String,
) {
    companion object {
        const val PREVIEW_LENGTH = 300

        /** 防止上游回显 Authorization/Key 时把密钥带进日志。 */
        fun sanitize(text: String): String =
            text.replace(Regex("""sk-[A-Za-z0-9_\-]{6,}"""), "sk-***")
                .replace(Regex("""(?i)(bearer\s+)[A-Za-z0-9_\-\.]+"""), "$1***")
    }
}

/**
 * OpenAI 兼容 Chat Completions 响应信封解析（纯 JVM，可单测）：
 * 取 `choices[0].message.content`，兼容字符串或 `[{type:"text", text:"..."}]` 数组两种形态。
 * 思考模型可能把答案放在 `reasoning_content`、把 content 留空，故提供 JSON 兜底提取；
 * 只负责取正文；字段级解析交给 [RecognitionResponseParser]。
 */
object OpenAiResponseParser {

    /** 返回助手消息正文；响应结构不合法或正文为空返回 null。 */
    fun extractAssistantContent(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val choices = root["choices"] as? JsonArray ?: return null
        val choice = choices.firstOrNull() as? JsonObject ?: return null
        val message = choice["message"] as? JsonObject
        val content = when (val raw = message?.get("content") ?: choice["text"]) {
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
        val direct = content?.takeIf { it.isNotBlank() }
        if (direct != null) return direct
        // 思考模型：最终答案可能只在 reasoning_content（取其中最后一个 JSON 对象）
        val reasoning = (message?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull
            ?: (choice["reasoning_content"] as? JsonPrimitive)?.contentOrNull
        return reasoning?.let { RecognitionResponseParser.extractJsonObject(it) }
    }

    /**
     * 解析 OpenAI 兼容流式响应的单条 SSE JSON：取 `choices[0].delta.content`。
     * 兼容 content 为字符串或 `[{type:"text", text:"..."}]` 数组；非内容块/非法 JSON 返回 null。
     */
    fun extractStreamDelta(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val choices = root["choices"] as? JsonArray ?: return null
        val choice = choices.firstOrNull() as? JsonObject ?: return null
        val delta = choice["delta"] as? JsonObject ?: return null
        return when (val raw = delta["content"]) {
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
    }

    /** `choices[0].finish_reason`：length 表示被 max_tokens 截断。 */
    fun extractFinishReason(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        return (choice["finish_reason"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    /** 生成本机诊断（正文预览已脱敏），用于 logcat 排查「返回内容异常」。 */
    fun diagnostics(body: String): OpenAiDiagnostics = OpenAiDiagnostics(
        finishReason = extractFinishReason(body),
        contentLength = extractAssistantContent(body)?.length ?: 0,
        preview = OpenAiDiagnostics.sanitize(body).take(OpenAiDiagnostics.PREVIEW_LENGTH),
    )

    /** 提取上游错误信息（只用于本机日志/排查，不向老人展示原始内容）。 */
    fun extractErrorMessage(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val error = root["error"] as? JsonObject ?: return null
        return (error["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}
