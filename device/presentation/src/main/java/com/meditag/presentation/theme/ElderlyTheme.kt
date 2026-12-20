package com.meditag.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 适老化主题常量：字号 ≥24sp、按钮 ≥64dp、高对比度。全局复用，不写魔法数字。 */
object ElderlySizes {
    val BodyText = 24.sp
    val TitleText = 32.sp
    val ButtonHeight = 64.dp
    val FieldHeight = 64.dp
    val Spacing = 20.dp
    val Padding = 24.dp

    /** 横屏内容最大宽度：超宽设备上居中收窄，避免 24sp 正文一行排 20 字以上导致串行。 */
    val ContentMaxWidth = 900.dp
}

/**
 * 高对比度语义色：过期=红、临期=棕橙、有效=深绿、未知=深灰。
 * 四个色块都是「白字」底色，实测对比度分别为 6.54 / 6.80 / 7.87 / 9.21，均超过 WCAG AA 的 4.5:1。
 */
object ElderlyColors {
    val Expired = Color(0xFFB3261E)
    val Expiring = Color(0xFF8A4B00)
    val Valid = Color(0xFF1B5E20)
    val Unknown = Color(0xFF44484D)
    val Error = Color(0xFFB3261E)
}

/**
 * 适老化大字排版：正文 24sp、标题 32sp；
 * bodySmall 抬到 18sp 是因为输入框浮起后的 label 走的就是这一档，默认 12sp 老人看不清。
 */
private val ElderlyTypography = Typography(
    titleLarge = TextStyle(fontSize = ElderlySizes.TitleText),
    bodyLarge = TextStyle(fontSize = ElderlySizes.BodyText),
    bodyMedium = TextStyle(fontSize = 20.sp),
    bodySmall = TextStyle(fontSize = 18.sp),
)

/**
 * 适老化配色：替换 Material3 默认紫色，改用深青绿主色 + 暖白底。
 * 选色依据（白字底 / 正文底，括号内为实测对比度）：
 * - primary 深青绿 #00564A（白字 8.64:1）：医疗感、沉稳，且比蓝紫在老年晶状体黄化下更易分辨。
 * - secondary 棕橙 #8A4B00（白字 6.80:1）：与「临期」语义同源，避免再用紫色作强调色。
 * - 底色暖白 #FFFBF8（正文 16.65:1）：比纯白降低眩光，长文更耐看。
 * - error 深红 #B3261E（白字 6.54:1）：错误/过期共用，保证一眼可辨。
 */
private val ElderlyLightColors = lightColorScheme(
    primary = Color(0xFF00564A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBE3),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF8A4B00),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDDB6),
    onSecondaryContainer = Color(0xFF2B1600),
    tertiary = Color(0xFF40566B),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFBF8),
    onBackground = Color(0xFF1A1C1B),
    surface = Color(0xFFFFFBF8),
    onSurface = Color(0xFF1A1C1B),
    surfaceVariant = Color(0xFFE4E9E6),
    onSurfaceVariant = Color(0xFF3F4A46),
    outline = Color(0xFF6F7A76),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

@Composable
fun ElderlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ElderlyLightColors,
        typography = ElderlyTypography,
        content = content,
    )
}
