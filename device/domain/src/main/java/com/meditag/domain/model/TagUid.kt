package com.meditag.domain.model

/**
 * 标签 UID 归一化（纯 Kotlin）：NFC 原始字节 → 大写十六进制；带分隔符/小写的输入统一清洗。
 * 对齐后台 TagUid：04:A1 与 04a1 必须视为同一张标签，否则会重复建档或反查失败。
 */
object TagUid {

    private const val MIN_LENGTH = 8
    private const val MAX_LENGTH = 20
    private const val HEX_DIGITS = "0123456789ABCDEF"

    /** 标签硬件 ID 字节 → 大写十六进制（无分隔符），如 04A1B2C3。 */
    fun fromBytes(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        val builder = StringBuilder(bytes.size * 2)
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            builder.append(HEX_DIGITS[value shr 4]).append(HEX_DIGITS[value and 0x0F])
        }
        return builder.toString()
    }

    /** 清洗成合法 UID：去掉冒号/短横线/空白并转大写；清洗后为空返回 null。 */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw.filterNot { it == ':' || it == '-' || it.isWhitespace() }.uppercase()
        return cleaned.ifEmpty { null }
    }

    /** 合法 UID：8..20 位、偶数长度、只含 0-9A-F（NFC 常见 4/7/10 字节）。 */
    fun isValid(uid: String?): Boolean {
        if (uid == null) return false
        if (uid.length !in MIN_LENGTH..MAX_LENGTH || uid.length % 2 != 0) return false
        return uid.all { it in HEX_DIGITS }
    }
}
