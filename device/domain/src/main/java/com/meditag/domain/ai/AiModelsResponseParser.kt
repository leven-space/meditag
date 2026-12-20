package com.meditag.domain.ai

import com.meditag.domain.model.AiModelInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 模型列表响应解析（纯 JVM，可单测）：
 * 1. DashScope 原生：`output.models[]`，取 model/name/description/capabilities/inference_metadata/model_info；
 *    - `capabilities` 含 `VU`（视觉理解）或 `inference_metadata.request_modality` 含 `Image` → 支持图像输入；
 *    - `capabilities` 含 `Reasoning` → 推理模型；
 *    - `model_info.context_window` / `model_info.max_output_tokens` → 上下文与最大输出。
 * 2. OpenAI 兼容：`data[].id`（无参数元信息，按模型名启发式标注是否视觉模型）。
 */
object AiModelsResponseParser {

    private val VISION_ID_PATTERN = Regex("(?:^|[-_.])(?:vl|vision|omni|qvq)(?:$|[-_.])|4o|vision", RegexOption.IGNORE_CASE)

    /** 解析 DashScope 原生模型列表；结构不符返回 null（调用方回退 OpenAI 兼容接口）。 */
    fun parseDashScope(body: String): List<AiModelInfo>? {
        val root = parseObject(body) ?: return null
        val output = root["output"] as? JsonObject ?: return null
        val models = output["models"] as? JsonArray ?: return null
        return models.mapNotNull { element ->
            (element as? JsonObject)?.let(::toDashScopeModel)
        }.distinctBy { it.id }
    }

    /** 解析 OpenAI 兼容 `/models`：`{ "data": [ { "id": "..." } ] }`。 */
    fun parseOpenAi(body: String): List<AiModelInfo>? {
        val root = parseObject(body) ?: return null
        val data = root["data"] as? JsonArray ?: return null
        return data.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id") ?: return@mapNotNull null
            AiModelInfo(
                id = id,
                supportsVision = VISION_ID_PATTERN.containsMatchIn(id),
                source = AiModelInfo.SOURCE_OPENAI,
            )
        }.distinctBy { it.id }
    }

    /** 提取上游错误描述（OpenAI `error.message` 或 DashScope `message`），只用于诊断提示。 */
    fun errorMessage(body: String): String? {
        val root = parseObject(body) ?: return null
        val nested = (root["error"] as? JsonObject)?.string("message")
        if (nested != null) return nested
        return root.string("message")
    }

    private fun toDashScopeModel(obj: JsonObject): AiModelInfo? {
        val id = obj.string("model") ?: return null
        val capabilities = obj.stringList("capabilities")
        val requestModalities = ((obj["inference_metadata"] as? JsonObject)?.get("request_modality"))
            ?.let(::stringListOf)
            .orEmpty()
        val responseModalities = ((obj["inference_metadata"] as? JsonObject)?.get("response_modality"))
            ?.let(::stringListOf)
            .orEmpty()
        val modelInfo = obj["model_info"] as? JsonObject
        // 视觉理解 = 显式 VU/全模态能力，或「输入含 Image 且输出含 Text/Text 之外的非纯生图」；
        // 纯生图/改图模型（输出只有 Image）不算识别可用的视觉对话模型。
        val acceptsImageInput = requestModalities.any { it.equals("Image", ignoreCase = true) } &&
            (responseModalities.isEmpty() || responseModalities.any { it.equals("Text", ignoreCase = true) })
        val supportsVision = capabilities.any {
            it.equals("VU", ignoreCase = true) || it.equals("Multimodal-Omni", ignoreCase = true)
        } || acceptsImageInput
        val supportsReasoning = capabilities.any { it.equals("Reasoning", ignoreCase = true) }
        return AiModelInfo(
            id = id,
            name = obj.string("name"),
            description = obj.string("description"),
            contextWindow = modelInfo?.int("context_window"),
            maxOutputTokens = modelInfo?.int("max_output_tokens"),
            supportsVision = supportsVision,
            supportsReasoning = supportsReasoning,
            capabilities = capabilities,
            source = AiModelInfo.SOURCE_DASHSCOPE,
        )
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.ifEmpty { null }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it > 0 }

    private fun JsonObject.stringList(key: String): List<String> = this[key]?.let(::stringListOf).orEmpty()

    private fun stringListOf(element: kotlinx.serialization.json.JsonElement): List<String> =
        (element as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
}
