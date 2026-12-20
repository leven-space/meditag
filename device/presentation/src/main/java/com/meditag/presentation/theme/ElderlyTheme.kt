package com.meditag.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.theme.ElderlyPalette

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
 * 深色高端医疗语义色：过期/错误=亮珊瑚红、临期=暖橙、有效=健康绿、未知=雾灰蓝。
 * 色值来自 domain 层 ElderlyPalette（单一来源），对三层深色背景对比度均 ≥4.5:1，
 * 由 domain 的 ColorContrastTest 守门，presentation 侧不再单独定义色值。
 */
object ElderlyColors {
    val Expired = Color(ElderlyPalette.Expired)
    val Expiring = Color(ElderlyPalette.Expiring)
    val Valid = Color(ElderlyPalette.Valid)
    val Unknown = Color(ElderlyPalette.Unknown)
    val Error = Color(ElderlyPalette.Error)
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
 * 深色高端医疗配色：深墨绿灰背景 + 亮医疗 teal 主色 + 分层表面。
 *
 * 为什么不用纯黑：纯黑在 OLED 上对比过强、老人易眩光，深墨绿灰 #121A1A 更柔和且保持高对比。
 * 为什么主色用亮 teal：深底上亮色按钮才醒目；按钮文字改深色 #0A1414（对比 9.89:1）。
 * 所有前景/背景组合的对比度实测见 docs/设备端UI升级_design.md，并由 ColorContrastTest 自动守门。
 * 字号/按钮尺寸常量不变，适老化红线不因换肤破坏。
 */
private val ElderlyDarkColors = darkColorScheme(
    primary = Color(ElderlyPalette.Primary),
    onPrimary = Color(ElderlyPalette.OnPrimary),
    primaryContainer = Color(ElderlyPalette.PrimaryContainer),
    onPrimaryContainer = Color(ElderlyPalette.OnPrimaryContainer),
    secondary = Color(ElderlyPalette.Secondary),
    onSecondary = Color(ElderlyPalette.OnSecondary),
    tertiary = Color(ElderlyPalette.Valid),
    onTertiary = Color(ElderlyPalette.OnPrimary),
    background = Color(ElderlyPalette.Background),
    onBackground = Color(ElderlyPalette.OnSurface),
    surface = Color(ElderlyPalette.Surface),
    onSurface = Color(ElderlyPalette.OnSurface),
    surfaceVariant = Color(ElderlyPalette.SurfaceVariant),
    onSurfaceVariant = Color(ElderlyPalette.OnSurfaceVariant),
    outline = Color(ElderlyPalette.Outline),
    error = Color(ElderlyPalette.Error),
    onError = Color(ElderlyPalette.OnPrimary),
    errorContainer = Color(ElderlyPalette.PrimaryContainer),
    onErrorContainer = Color(ElderlyPalette.OnPrimaryContainer),
)

@Composable
fun ElderlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ElderlyDarkColors,
        typography = ElderlyTypography,
        content = content,
    )
}
