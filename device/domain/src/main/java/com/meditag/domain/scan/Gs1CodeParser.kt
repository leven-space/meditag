package com.meditag.domain.scan

import java.time.LocalDate
import java.util.Locale

/**
 * 包装码里的**确定性**字段解析（纯 JVM，可单测）：GS1 `(01)` 商品码、`(11)` 生产日期、
 * `(17)` 有效期、`(10)` 批号。药品追溯 DataMatrix / GS1-128 常把有效期直接印在码里，
 * 这部分不该交给大模型猜，解析出的日期以置信度 1 回填表单。
 *
 * 支持三种写法：
 * - 括号式：`(01)06901234567892(17)270301(10)B2401`（`TraceCodeDetector` 识别的写法）；
 * - FNC1 / GS 分隔：`]d2` 前缀 + `\u001D` 分组符；
 * - 无分隔符固定长度串：`01069012345678921727030110B2401`。
 *
 * 只做语法解析与日期规范化，不联网、不查药品数据库。
 */
object Gs1CodeParser {

    private const val GS = '\u001D'
    private val PAREN_AI = Regex("""\((\d{2,4})\)([^()　]*)""")
    private val FNC1_PREFIX = Regex("""^\](?:d2|C1|Q3|e0)""", RegexOption.IGNORE_CASE)
    private val DATE_AI_LENGTH = 6
    private val GTIN_LENGTH = 14

    /** 解析结果；无法确定的字段为 null，绝不推算。 */
    data class ParsedCode(
        val gtin: String? = null,
        val productionDate: String? = null,
        val expiryDate: String? = null,
        val batch: String? = null,
    ) {
        val hasDates: Boolean get() = productionDate != null || expiryDate != null
    }

    fun parse(raw: String, today: LocalDate = LocalDate.now()): ParsedCode {
        if (raw.isBlank()) return ParsedCode()
        val normalized = raw.trim()
            .replace('（', '(')
            .replace('）', ')')
            .let { FNC1_PREFIX.replace(it, "") }
            .trim()

        val fields = when {
            normalized.contains('(') -> parseParenForm(normalized)
            normalized.contains(GS) -> parseSeparatedForm(normalized.split(GS), fixedWidth = false)
            else -> parseSeparatedForm(listOf(normalized), fixedWidth = true)
        }

        return ParsedCode(
            gtin = fields["01"]?.filter(Char::isDigit)?.takeIf { it.isNotEmpty() },
            productionDate = fields["11"]?.let { normalizeGs1Date(it, today) },
            expiryDate = fields["17"]?.let { normalizeGs1Date(it, today) },
            batch = fields["10"]?.takeIf { it.isNotEmpty() },
        )
    }

    private fun parseParenForm(text: String): Map<String, String> =
        PAREN_AI.findAll(text).associate { match ->
            match.groupValues[1] to match.groupValues[2].trim()
        }

    /** 把分组段逐个按 AI 前缀切开；`fixedWidth=true` 时按 GS1 固定长度 AI 依次推进。 */
    private fun parseSeparatedForm(segments: List<String>, fixedWidth: Boolean): Map<String, String> {
        val fields = mutableMapOf<String, String>()
        segments.forEach { segment ->
            var rest = segment.trim()
            while (rest.isNotEmpty()) {
                val ai = when {
                    rest.length < 2 -> return@forEach
                    rest.startsWith("01") || rest.startsWith("11") ||
                        rest.startsWith("17") || rest.startsWith("10") || rest.startsWith("21") ->
                        rest.take(2)
                    else -> return@forEach // 未知 AI 长度不定，停止解析而非猜字段
                }
                val body = rest.drop(2)
                val (value, remaining) = when {
                    ai == "01" -> splitFixed(body, GTIN_LENGTH)
                    ai == "11" || ai == "17" -> splitFixed(body, DATE_AI_LENGTH)
                    !fixedWidth -> body.take(BATCH_MAX_LENGTH) to ""
                    else -> body.take(BATCH_MAX_LENGTH) to ""
                }
                if (fields[ai] == null && value.isNotEmpty()) fields[ai] = value
                rest = remaining
            }
        }
        return fields
    }

    private fun splitFixed(body: String, length: Int): Pair<String, String> =
        if (body.length >= length) {
            body.take(length) to body.drop(length)
        } else {
            body to ""
        }

    /**
     * GS1 `YYMMDD` → 表单口径 `YYYY-MM`。世纪按 GS1 的 50 年窗口选取，
     * 使年份落在 [today-50, today+49]；`DD=00` 表示月末，仍只保留到月。
     */
    fun normalizeGs1Date(raw: String, today: LocalDate = LocalDate.now()): String? {
        if (raw.length != DATE_AI_LENGTH || raw.any { !it.isDigit() }) return null
        val yy = raw.take(2).toInt()
        val month = raw.substring(2, 4).toInt()
        val day = raw.substring(4, 6).toInt()
        if (month !in 1..12 || day !in 0..31) return null
        var year = 2000 + yy
        while (year < today.year - 50) year += 100
        while (year > today.year + 49) year -= 100
        return String.format(Locale.ROOT, "%04d-%02d", year, month)
    }

    private const val BATCH_MAX_LENGTH = 20
}
