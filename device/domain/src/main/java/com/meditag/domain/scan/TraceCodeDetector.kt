package com.meditag.domain.scan

/**
 * 药品追溯码识别（纯 JVM，可单测）。
 *
 * 覆盖国内药盒上常见的两种形态：
 * - 「码上放心」等 20 位数字追溯码（印在一维码下方或直接印在盒面，OCR 可能带空格/连字符）；
 * - GS1 DataMatrix / 一维 GS1-128：`(01)` 商品码 + `(17)` 有效期 + `(10)` 批号，
 *   或 FNC1（`]d2` / ASCII 29 分组符）分隔的等价写法。
 *
 * 只做语法判定，不联网、不查询药品数据库。
 */
object TraceCodeDetector {

    private const val TRACE_CODE_LENGTH = 20
    private const val GS = '\u001D'

    /** 20 位连续数字（允许数字间夹空格、连字符、全角空格）；前后不能再紧跟数字。 */
    private val DIGIT_GROUP = Regex("""(?<!\d)\d(?:[\s\-]?\d){19}(?!\d)""")

    /** GS1 应用标识符写法：(01)...(17)... 或 01 后跟 14 位、17 后跟 6 位。 */
    private val GS1_PAREN = Regex("""\(01\)(\d{14}).*?\(17\)(\d{6})""", RegexOption.DOT_MATCHES_ALL)

    /** 完整 GS1 链：(01) 起头，后面可跟 (17) 有效期、(10) 批号、(21) 序列号等。 */
    private val GS1_FULL = Regex("""\(01\)\d{14}(?:\(\d{2,4}\)[A-Za-z0-9\-]+)+""")
    private val GS1_FNC1 = Regex("""(?:\]d2|]d2|\u001D)?01(\d{14})(?:[\u001D(]?17)(\d{6})""")

    /**
     * 从一段 OCR 文本里找出最像药品追溯码的内容；找不到返回 null。
     * 20 位数字优先于 GS1 组合串（盒面通常把 20 位数字单独印出来，最可靠）。
     */
    fun findInText(text: String): String? {
        if (text.isBlank()) return null
        val normalized = text.replace('（', '(').replace('）', ')')
        val gs1 = (GS1_FULL.find(normalized) ?: GS1_PAREN.find(normalized))?.value
        val twentyDigits = DIGIT_GROUP.findAll(normalized)
            .map { it.value.filter(Char::isDigit) }
            .firstOrNull { it.length == TRACE_CODE_LENGTH }
        return twentyDigits ?: gs1?.let(::compact)
    }

    /** 判断一段码文本本身是否是药品追溯码（用于给 ZXing 读出的码分类）。 */
    fun classify(text: String, format: String = ""): BarcodeResult {
        val trimmed = text.trim()
        val digits = trimmed.filter(Char::isDigit)
        val kind = when {
            isTraceCode(trimmed) -> BarcodeKind.TRACE_CODE
            format.equals("QR_CODE", ignoreCase = true) ||
                format.equals("DATA_MATRIX", ignoreCase = true) -> BarcodeKind.OTHER
            else -> BarcodeKind.PRODUCT_CODE
        }
        return BarcodeResult(text = trimmed, format = format, kind = kind)
    }

    /** 20 位纯数字，或含 GS1 有效期/批号的组合码，都视为追溯码。 */
    fun isTraceCode(text: String): Boolean {
        val normalized = text.replace('（', '(').replace('）', ')')
        if (GS1_PAREN.containsMatchIn(normalized) || GS1_FNC1.containsMatchIn(normalized)) return true
        val digits = normalized.filter(Char::isDigit)
        return digits.length == TRACE_CODE_LENGTH && normalized.any { it.isDigit() } &&
            // 允许分组符，但不允许混入中文/字母标签（交给 OCR 文本分支处理）
            normalized.all { it.isDigit() || it.isWhitespace() || it == '-' || it == GS || it == '(' || it == ')' }
    }

    /** 去掉分组用的空白/连字符，保留括号式 GS1 串原样便于 AI 理解。 */
    private fun compact(raw: String): String =
        if (raw.startsWith("(")) raw else raw.filter { it.isDigit() }
}
