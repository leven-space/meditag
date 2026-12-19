package com.meditag.domain.model

/**
 * 扫码原始串 → 可上送云端的追溯码（纯 Kotlin，可单测）。
 * 现实里的码有两类：药监 20 位追溯码（纯数字）与 GS1 DataMatrix（`01` GTIN + `17` 效期 + `21` 序列号，
 * 组间用 GS 分隔符）。这里只做「清洗成一段干净码数据」，字段解析一律交给云端 AI（契约 §3.11）。
 */
object TraceCode {

    /** GS1 分隔符（FNC1 / ASCII 29）。 */
    private const val GS = '\u001D'

    /** 药监追溯码最短长度：过短的串多半是误扫，不当作追溯码。 */
    private const val MIN_LENGTH = 8

    /**
     * 清洗扫到的原始内容：
     * 去掉 symbology 标识符（`]d2` 等 4 字符前缀）、GS 分隔符与空白，转大写。
     * 仍是 GS1 串时优先取 `01` 后面的 GTIN 段（追溯码在这里），否则整串作为码数据。
     * 空白或过短返回 null，页面提示重新扫。
     */
    fun fromScan(raw: String?): String? {
        val cleaned = clean(raw) ?: return null
        val gtin = gtinOf(cleaned)
        val code = gtin ?: cleaned
        return code.takeIf { it.length >= MIN_LENGTH }
    }

    /** 清洗但不做长度判断，供页面回显原始码（便于人工核对）。 */
    fun clean(raw: String?): String? {
        if (raw == null) return null
        var value = raw.trim()
        // 扫码库常在串首带 3 字符 symbology 标识符，如 ]d2（DataMatrix）、]C1、]Q1
        if (value.length > 3 && value[0] == ']') value = value.substring(3)
        val kept = value.filterNot { it == GS || it.isWhitespace() || it == '(' || it == ')' }
        return kept.uppercase().ifEmpty { null }
    }

    /** GS1 `01` AI 后面紧跟 14 位 GTIN；不是这种形状返回 null。 */
    private fun gtinOf(code: String): String? {
        if (!code.startsWith("01")) return null
        val gtin = code.substring(2, minOf(16, code.length))
        return gtin.takeIf { it.length == 14 && it.all { ch -> ch.isDigit() } }
    }
}
