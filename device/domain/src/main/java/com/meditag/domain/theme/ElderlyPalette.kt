package com.meditag.domain.theme

/**
 * 深色高端医疗配色常量（纯 JVM，ARGB Long，不依赖 Android Color）。
 *
 * presentation 层把这些值转成 androidx.compose.ui.graphics.Color，保证「设计—实现—测试」单一色值来源。
 * 每个前景色对三层深色背景的对比度均 ≥4.5:1，由 ColorContrastTest 守门。
 */
object ElderlyPalette {
    // 背景分层：不是纯黑，降低眩光；surface 逐层提亮形成卡片层次
    val Background = 0xFF121A1A.toLong()
    val Surface = 0xFF1E2A2A.toLong()
    val SurfaceVariant = 0xFF2A3A38.toLong()

    // 主色：亮医疗 teal，深底上醒目；按钮文字用深色保证对比
    val Primary = 0xFF4DD0C1.toLong()
    val OnPrimary = 0xFF0A1414.toLong()
    val PrimaryContainer = 0xFF00695C.toLong()
    val OnPrimaryContainer = 0xFFB8F5E9.toLong()

    // 强调色：暖橙，与主 teal 同源的「临期」语义
    val Secondary = 0xFFFFB74D.toLong()
    val OnSecondary = 0xFF2B1600.toLong()

    // 正文与轮廓
    val OnSurface = 0xFFE8F1EF.toLong()
    val OnSurfaceVariant = 0xFFBCC9C5.toLong()
    val Outline = 0xFF7E918C.toLong()

    // 语义状态色（深底适配，实测对比度见 design.md）
    val Valid = 0xFF66BB6A.toLong()
    val Expiring = 0xFFFFB74D.toLong()
    val Expired = 0xFFFF8A80.toLong()
    val Unknown = 0xFF90A4AE.toLong()
    val Error = 0xFFFF8A80.toLong()

    /** 便于测试失败信息里打印十六进制色值。 */
    fun hex(argb: Long): String = "#${(argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')}"
}

/** WCAG 2.1 相对亮度与对比度计算（与浏览器/设计工具口径一致）。 */
object ContrastRatio {

    /** 计算两个 ARGB 颜色的对比度，返回 1.0–21.0。 */
    fun of(a: Long, b: Long): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        val (hi, lo) = if (l1 >= l2) l1 to l2 else l2 to l1
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun luminance(argb: Long): Double {
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun channel(byte: Long): Double {
        val v = byte / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun Double.pow(exp: Double): Double = Math.pow(this, exp)
}
