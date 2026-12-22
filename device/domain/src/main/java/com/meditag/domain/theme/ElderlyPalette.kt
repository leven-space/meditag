package com.meditag.domain.theme

/**
 * 方案 B「清砚 Clear Clinical」配色常量（纯 JVM，ARGB Long，不依赖 Android Color）。
 *
 * 雾蓝灰底 + 医疗蓝主色 + 堇紫识别色；语义状态色统一「实色白字 / 浅底深字」两对。
 * presentation 层把这些值转成 androidx.compose.ui.graphics.Color，保证「设计—实现—测试」单一色值来源。
 * 所有正文/按钮/状态文字组合的对比度 ≥4.5:1，由 ColorContrastTest 守门。
 * 注：HTML 原型里的 #0F975B / #CF7D07 / #6C7C92 实色配白字仅 3.2–4.2:1，落地时在同色相内
 * 分别加深为 [Valid] / [Expiring] / [Unknown]，以满足适老无障碍对比度红线。
 */
object ElderlyPalette {
    // 版面：雾蓝灰底（配极轻纵向渐变）+ 纯白卡片 + 浅蓝输入槽与分隔线
    val Background = 0xFFECF1F8.toLong()
    val BackgroundTop = 0xFFEEF3FA.toLong()
    val BackgroundBottom = 0xFFE9EFF7.toLong()
    val Surface = 0xFFFFFFFF.toLong()
    val SurfaceVariant = 0xFFF0F4FA.toLong()
    val Separator = 0xFFDEE6F1.toLong()
    val CardBorder = 0xFFE3EAF4.toLong()

    // 主色：医疗蓝 #1268D6，白字对比 5.28:1；渐变起止用于主按钮的微立体纵向渐变
    val Primary = 0xFF1268D6.toLong()
    val OnPrimary = 0xFFFFFFFF.toLong()
    val PrimaryContainer = 0xFFE0ECFD.toLong()
    val OnPrimaryContainer = 0xFF0B4FA6.toLong()
    val PrimaryGradientStart = 0xFF2378E4.toLong()
    val PrimaryGradientEnd = 0xFF0F5FC9.toLong()

    // 辅助/识别色：堇紫，专用于「碰一碰识别」徽章、识别页状态环与扫码框
    val Recognize = 0xFF6A48D6.toLong()
    val OnRecognize = 0xFFFFFFFF.toLong()
    val RecognizeSoft = 0xFFECE7FC.toLong()
    val OnRecognizeSoft = 0xFF5131B3.toLong()

    // 正文与轮廓（对 背景/卡片/输入槽 三底均 ≥4.5:1）
    val OnSurface = 0xFF0E2036.toLong()
    val OnSurfaceVariant = 0xFF50637B.toLong()
    val Outline = 0xFFC2D0E3.toLong()

    // 语义状态色：实色用于圆形徽章（白图标 ≥4.5:1），浅底深字用于提示条（≥4.5:1）
    val Valid = 0xFF0B7A49.toLong()
    val OnValid = 0xFFFFFFFF.toLong()
    val ValidSoft = 0xFFDDF4E8.toLong()
    val OnValidSoft = 0xFF0A6A3E.toLong()

    val Expiring = 0xFFB45309.toLong()
    val OnExpiring = 0xFFFFFFFF.toLong()
    val ExpiringSoft = 0xFFFBF0D5.toLong()
    val OnExpiringSoft = 0xFF905509.toLong()

    val Expired = 0xFFDB2A2A.toLong()
    val OnExpired = 0xFFFFFFFF.toLong()
    val ExpiredSoft = 0xFFFCE2E0.toLong()
    val OnExpiredSoft = 0xFFA31D1D.toLong()

    val Unknown = 0xFF5A6B82.toLong()
    val OnUnknown = 0xFFFFFFFF.toLong()
    val UnknownSoft = 0xFFE8EDF5.toLong()
    val OnUnknownSoft = 0xFF48586E.toLong()

    val Error = 0xFFDB2A2A.toLong()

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
