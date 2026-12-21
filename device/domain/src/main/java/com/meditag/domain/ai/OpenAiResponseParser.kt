package com.meditag.domain.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
        private val SECRET_KEY = Regex("""sk-[A-Za-z0-9_\-]{6,}""")
        private val BEARER_TOKEN = Regex("""(?i)(bearer\s+)[A-Za-z0-9_\-\.]+""")

        /** 防止上游回显 Authorization/Key 时把密钥带进日志。 */
        fun sanitize(text: String): String =
            text.replace(SECRET_KEY, "sk-***").replace(BEARER_TOKEN, "$1***")
    }
}

/**
 * OpenAI 兼容 Chat Completions 响应信封解析（纯 JVM，可单测）：
 * 取 `choices[0].message.content`，兼容字符串或 `[{type:"text", text:"..."}]` 数组两种形态。
 * 思考模型可能把答案放在 `reasoning_content`、把 content 留空，故提供 JSON 兜底提取；
 * 只负责取正文；字段级解析交给 [RecognitionResponseParser]。
 *
 * 大响应/流式分片都只解析一次 JSON：调用方用 [parseEnvelope] / [parseStreamChunk] 一次拿到
 * 结束原因、正文与错误信息，避免同一份 JSON 重复解析多次。
 */
object OpenAiResponseParser {

    /** 非流式响应信封：结束原因 + 助手正文（无正文时为 null）。 */
    data class Envelope(val finishReason: String?, val content: String?)

    /** 流式单条 SSE 分片：错误信息 / 结束原因 / 文本增量。 */
    data class StreamChunk(val error: String?, val finishReason: String?, val delta: String?)

    /** 一次解析拿到结束原因与助手正文；响应不是 JSON 对象返回 null。 */
    fun parseEnvelope(body: String): Envelope? {
        val root = parseRoot(body) ?: return null
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val finishReason = finishReasonOf(choice)
        val message = choice?.get("message") as? JsonObject
        val direct = contentOf(message?.get("content") ?: choice?.get("text"))
            ?.takeIf { it.isNotBlank() }
        if (direct != null) return Envelope(finishReason, direct)
        // 思考模型：最终答案可能只在 reasoning_content（取其中最后一个 JSON 对象）
        val reasoning = (message?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull
            ?: (choice?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull
        return Envelope(finishReason, reasoning?.let { RecognitionResponseParser.extractJsonObject(it) })
    }

    /** 一次解析流式分片：错误信息、结束原因与增量文本。 */
    fun parseStreamChunk(payload: String): StreamChunk {
        val root = parseRoot(payload) ?: return StreamChunk(null, null, null)
        val error = errorMessageOf(root)
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val delta = contentOf((choice?.get("delta") as? JsonObject)?.get("content"))
        return StreamChunk(error, finishReasonOf(choice), delta)
    }

    /** 返回助手消息正文；响应结构不合法或正文为空返回 null。 */
    fun extractAssistantContent(body: String): String? = parseEnvelope(body)?.content

    /**
     * 解析 OpenAI 兼容流式响应的单条 SSE JSON：取 `choices[0].delta.content`。
     * 兼容 content 为字符串或 `[{type:"text", text:"..."}]` 数组；非内容块/非法 JSON 返回 null。
     */
    fun extractStreamDelta(body: String): String? = parseStreamChunk(body).delta

    /** 生成本机诊断（正文预览已脱敏），用于 logcat 排查「返回内容异常」。 */
    fun diagnostics(body: String): OpenAiDiagnostics {
        val envelope = parseEnvelope(body)
        return OpenAiDiagnostics(
            finishReason = envelope?.finishReason,
            contentLength = envelope?.content?.length ?: 0,
            preview = OpenAiDiagnostics.sanitize(body).take(OpenAiDiagnostics.PREVIEW_LENGTH),
        )
    }

    /** 提取上游错误信息（只用于本机日志/排查，不向老人展示原始内容）。 */
    fun extractErrorMessage(body: String): String? = parseRoot(body)?.let(::errorMessageOf)

    private fun parseRoot(body: String): JsonObject? =
        runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject

    private fun finishReasonOf(choice: JsonObject?): String? =
        (choice?.get("finish_reason") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun errorMessageOf(root: JsonObject): String? {
        val error = root["error"] as? JsonObject ?: return null
        return (error["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    private fun contentOf(raw: JsonElement?): String? = when (raw) {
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
