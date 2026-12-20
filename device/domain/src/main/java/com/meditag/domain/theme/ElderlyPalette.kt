package com.meditag.domain.theme

/**
 * iPhone 健康风格浅色配色常量（纯 JVM，ARGB Long，不依赖 Android Color）。
 *
 * presentation 层把这些值转成 androidx.compose.ui.graphics.Color，保证「设计—实现—测试」单一色值来源。
 * 版面为 iOS 分组浅灰底 + 纯白卡片；主色沿用品牌 Teal，健康红专用于「识别」；状态色配浅底深字。
 * 所有正文/按钮/状态文字组合的对比度 ≥4.5:1，由 ColorContrastTest 守门。
 */
object ElderlyPalette {
    // 版面：iOS 分组浅灰底 + 纯白卡片 + 输入槽
    val Background = 0xFFF2F2F7.toLong()
    val Surface = 0xFFFFFFFF.toLong()
    val SurfaceVariant = 0xFFE9E9EE.toLong()
    val Separator = 0xFFE5E5EA.toLong()

    // 主色：品牌 Teal（胶囊主色），白字对比 4.71:1
    val Primary = 0xFF047F92.toLong()
    val OnPrimary = 0xFFFFFFFF.toLong()
    val PrimaryContainer = 0xFFDDF1F4.toLong()
    val OnPrimaryContainer = 0xFF0B4F5C.toLong()

    // 辅助色：健康红玫瑰，专用于「识别药品」徽章与结果页状态环，白字对比 6.29:1
    val Rose = 0xFFBE123C.toLong()
    val OnRose = 0xFFFFFFFF.toLong()
    val RoseSoft = 0xFFFFE4E6.toLong()
    val OnRoseSoft = 0xFF9F1239.toLong()

    // 正文与轮廓（对 背景/卡片/输入槽 三底均 ≥4.5:1）
    val OnSurface = 0xFF1C1C1E.toLong()
    val OnSurfaceVariant = 0xFF636366.toLong()
    val Outline = 0xFFC7C7CC.toLong()

    // 语义状态色：实色用于圆形徽章（白图标 ≥4.5:1），浅底深字用于提示条（≥4.5:1）
    val Valid = 0xFF1F7A34.toLong()
    val OnValid = 0xFFFFFFFF.toLong()
    val ValidSoft = 0xFFE6F4EA.toLong()
    val OnValidSoft = 0xFF14532D.toLong()

    val Expiring = 0xFFB45309.toLong()
    val OnExpiring = 0xFFFFFFFF.toLong()
    val ExpiringSoft = 0xFFFFF1E0.toLong()
    val OnExpiringSoft = 0xFF7A3A00.toLong()

    val Expired = 0xFFC81E1E.toLong()
    val OnExpired = 0xFFFFFFFF.toLong()
    val ExpiredSoft = 0xFFFFE8EA.toLong()
    val OnExpiredSoft = 0xFF8E0010.toLong()

    val Unknown = 0xFF5C5C61.toLong()
    val OnUnknown = 0xFFFFFFFF.toLong()
    val UnknownSoft = 0xFFECECF0.toLong()
    val OnUnknownSoft = 0xFF3A3A3C.toLong()

    val Error = 0xFFC81E1E.toLong()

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
