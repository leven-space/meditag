package com.meditag.domain.ai

import com.meditag.domain.model.DrugInstruction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * 说明书查询响应解析（纯 JVM，可单测）：只认 [DrugInstruction.CONTENT_FIELDS] 白名单，
 * 剥掉模型附带的 Markdown 代码围栏/前后说明，超长或非法内容整字段丢弃，置信度限定在 [0,1]。
 */
object DrugInstructionParser {

    private const val MAX_SHORT_LENGTH = 120
    private const val MAX_LONG_LENGTH = 300

    fun parse(raw: String): DrugInstruction? {
        val text = RecognitionResponseParser.extractJsonObject(raw) ?: return null
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        fun field(key: String): String? {
            val primitive = root[key] as? JsonPrimitive ?: return null
            if (primitive === JsonNull || !primitive.isString) return null
            val limit = if (key in SHORT_FIELDS) MAX_SHORT_LENGTH else MAX_LONG_LENGTH
            val value = primitive.content.trim().replace(WHITESPACE, " ")
            return value.takeIf { it.isNotEmpty() && it.length <= limit }
        }
        val confidence = (root["confidence"] as? JsonPrimitive)?.doubleOrNull
            ?.takeIf { it.isFinite() && it in 0.0..1.0 }?.toFloat() ?: 0f
        return DrugInstruction(
            name = field("name"),
            genericName = field("genericName"),
            spec = field("spec"),
            manufacturer = field("manufacturer"),
            approvalNumber = field("approvalNumber"),
            indications = field("indications"),
            usage = field("usage"),
            adverseReactions = field("adverseReactions"),
            contraindications = field("contraindications"),
            precautions = field("precautions"),
            storage = field("storage"),
            confidence = confidence,
        )
    }

    private val SHORT_FIELDS = setOf(
        "name", "genericName", "spec", "manufacturer", "approvalNumber",
    )
    private val WHITESPACE = Regex("""\s+""")
}
