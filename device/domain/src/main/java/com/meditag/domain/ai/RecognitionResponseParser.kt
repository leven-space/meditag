package com.meditag.domain.ai

import com.meditag.domain.model.MedicineCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.util.Locale

/** 模型响应无法解析为候选字段（不是 JSON 对象）。由仓储转成用户可读的「返回内容异常」提示。 */
class RecognitionParseException(message: String) : RuntimeException(message)

/**
 * 提示词 v5 响应解析（纯 JVM，可单测）。
 *
 * 容错但不放水：
 * - 支持 `{"name":{"value":"...","confidence":0.9,"frame":1}}`；字段写成纯字符串按 confidence=0 处理（等于不预填）；
 * - 置信度缺失或不在 [0,1] 一律按 0 处理（不做百分比换算，避免把 95 当 100%）；
 * - 证据帧 frame 只接受 1..6 的整数（数字或数字字符串），缺失/越界一律 null（不猜来源）；
 * - 日期兼容 2027-03 / 2027/3 / 2027年3月 / 2027-03-15，统一输出 YYYY-MM；非法日期整字段丢弃；
 * - 超长文本、超长或过短的追溯码整字段丢弃。
 */
object RecognitionResponseParser {

    private const val MAX_TEXT_LENGTH = 120
    private const val MAX_CODE_LENGTH = 64
    private const val MIN_CODE_LENGTH = 4

    /** 单次识别最多 6 帧画面（与 VideoCapturePlan.MAX_FRAMES 一致），证据帧越界视为无效。 */
    private const val MAX_FRAME_INDEX = 6

    private val DATE_PATTERN = Regex(
        """^(\d{4})\s*[-/.年]\s*(\d{1,2})(?:\s*[-/.月]\s*(\d{1,2})\s*日?)?\s*月?$""",
    )
    private val WHITESPACE = Regex("""\s+""")

    fun parse(raw: String): MedicineCandidate {
        val root = parseObject(raw) ?: throw RecognitionParseException("返回内容不是 JSON 对象")
        val name = readTextField(root, "name", MAX_TEXT_LENGTH)
        val productionDate = readDateField(root, "productionDate")
        val expiryDate = readDateField(root, "expiryDate")
        val traceCode = readCodeField(root, "traceCode")
        return MedicineCandidate(
            name = name?.value,
            nameConfidence = name?.confidence ?: 0f,
            productionDate = productionDate?.value,
            productionDateConfidence = productionDate?.confidence ?: 0f,
            expiryDate = expiryDate?.value,
            expiryDateConfidence = expiryDate?.confidence ?: 0f,
            traceCode = traceCode?.value,
            traceCodeConfidence = traceCode?.confidence ?: 0f,
            nameFrame = name?.frame,
            productionDateFrame = productionDate?.frame,
            expiryDateFrame = expiryDate?.frame,
            traceCodeFrame = traceCode?.frame,
        )
    }

    /** 把模型可能附带的 Markdown 代码围栏或前后说明剥离，只留 JSON 对象文本。 */
    internal fun extractJsonObject(raw: String): String? {
        var text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("```")) {
            text = text.substringAfter('\n', "").trim()
            if (text.endsWith("```")) text = text.dropLast(3).trim()
        }
        if (text.startsWith("{")) return text
        if (text.startsWith("[")) return null
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    /** 日期规范化：只接受完整年月（可带日），统一为 YYYY-MM；非法返回 null。 */
    fun normalizeDate(raw: String): String? {
        val match = DATE_PATTERN.matchEntire(raw.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        if (year !in 1900..2200 || month !in 1..12) return null
        val dayRaw = match.groupValues[3]
        if (dayRaw.isNotEmpty()) {
            val day = dayRaw.toIntOrNull() ?: return null
            if (day !in 1..31) return null
        }
        return String.format(Locale.ROOT, "%04d-%02d", year, month)
    }

    private fun parseObject(raw: String): JsonObject? {
        val text = extractJsonObject(raw) ?: return null
        return runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject
    }

    private fun readTextField(root: JsonObject, key: String, maxLength: Int): Field? {
        val field = readField(root, key) ?: return null
        val value = field.value ?: return null
        val normalized = value.replace(WHITESPACE, " ").trim()
        if (normalized.isEmpty() || normalized.length > maxLength) return null
        return field.copy(value = normalized)
    }

    private fun readDateField(root: JsonObject, key: String): Field? {
        val field = readField(root, key) ?: return null
        val normalized = normalizeDate(field.value ?: return null) ?: return null
        return field.copy(value = normalized)
    }

    private fun readCodeField(root: JsonObject, key: String): Field? {
        val field = readField(root, key) ?: return null
        val normalized = field.value?.filterNot { it.isWhitespace() } ?: return null
        if (normalized.length < MIN_CODE_LENGTH || normalized.length > MAX_CODE_LENGTH) return null
        return field.copy(value = normalized)
    }

    private fun readField(root: JsonObject, key: String): Field? {
        val element = root[key] ?: return null
        if (element is JsonNull) return null
        return when (element) {
            is JsonPrimitive -> {
                if (element.isString || element.doubleOrNull != null) {
                    val value = element.content.trim().ifEmpty { null }
                    Field(value, 0f, null)
                } else {
                    null
                }
            }

            is JsonObject -> {
                val valueElement = element["value"]
                val value = when {
                    valueElement == null || valueElement is JsonNull -> null
                    valueElement is JsonPrimitive -> valueElement.content.trim().ifEmpty { null }
                    else -> null
                }
                Field(value, parseConfidence(element["confidence"]), parseFrame(element["frame"]))
            }

            else -> null
        }
    }

    /** 只接受 [0,1] 数值；缺失、非法或越界一律 0（不可信）。 */
    private fun parseConfidence(element: JsonElement?): Float {
        val primitive = element as? JsonPrimitive ?: return 0f
        if (primitive is JsonNull) return 0f
        val value = primitive.doubleOrNull ?: primitive.content.trim().toDoubleOrNull() ?: return 0f
        if (!value.isFinite() || value < 0.0 || value > 1.0) return 0f
        return value.toFloat()
    }

    /** 证据画面序号：只接受 1..6 的整数（容忍 1.0 或 "1"），其余一律 null。 */
    private fun parseFrame(element: JsonElement?): Int? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val value = primitive.doubleOrNull ?: primitive.content.trim().toDoubleOrNull() ?: return null
        if (!value.isFinite() || value != value.toInt().toDouble()) return null
        val index = value.toInt()
        return index.takeIf { it in 1..MAX_FRAME_INDEX }
    }

    private data class Field(val value: String?, val confidence: Float, val frame: Int?)
}
