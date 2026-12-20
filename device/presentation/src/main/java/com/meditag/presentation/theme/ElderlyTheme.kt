package com.meditag.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.theme.ElderlyPalette

/**
 * iPhone 健康风格版式常量：分组浅灰底、白色大圆角卡片、胶囊按钮。
 * 适老化红线保持不变：字号 ≥24sp、主按钮/输入区 ≥64dp；所有尺寸走常量，不写魔法数字。
 */
object ElderlySizes {
    /** 正文与说明最小字号（适老化下限）。 */
    val BodyText = 24.sp

    /** 卡片标题。 */
    val CardTitleText = 28.sp

    /** 页面大标题（iOS Large Title）。 */
    val TitleText = 40.sp

    /** 醒目数字/药名（结果页）。 */
    val DisplayText = 40.sp

    val ButtonHeight = 64.dp
    val FieldHeight = 64.dp
    val IconButtonSize = 64.dp
    val IconBadgeSize = 56.dp
    val Spacing = 16.dp
    val Padding = 20.dp
    val VerticalPadding = 16.dp
    val CardPadding = 20.dp
    val CardRadius = 22.dp
    val ControlRadius = 16.dp

    /** 横屏内容最大宽度：超宽设备上居中收窄，避免正文一行排 20 字以上导致串行。 */
    val ContentMaxWidth = 1040.dp

    /** 高度低于该值视为紧凑横屏（如 904×407dp 手机横屏，安全区后约 347dp 可用）：去滚动、压缩留白。 */
    const val COMPACT_HEIGHT_THRESHOLD_DP = 480

    /** 紧凑模式页级垂直内边距与块间距（字号/按钮尺寸不缩）。 */
    val CompactVerticalPadding = 8.dp
    val CompactSpacing = 8.dp
    val CompactPadding = 12.dp
}

/**
 * iPhone 健康风格浅色语义色：色值来自 domain 层 ElderlyPalette（单一来源），
 * 由 domain 的 ColorContrastTest 守门，presentation 侧不再单独定义色值。
 */
object ElderlyColors {
    val Expired = Color(ElderlyPalette.Expired)
    val Expiring = Color(ElderlyPalette.Expiring)
    val Valid = Color(ElderlyPalette.Valid)
    val Unknown = Color(ElderlyPalette.Unknown)
    val Error = Color(ElderlyPalette.Error)
    val Rose = Color(ElderlyPalette.Rose)
    val RoseSoft = Color(ElderlyPalette.RoseSoft)
    val OnRoseSoft = Color(ElderlyPalette.OnRoseSoft)
    val PrimarySoft = Color(ElderlyPalette.PrimaryContainer)
    val OnPrimarySoft = Color(ElderlyPalette.OnPrimaryContainer)
    val ValidSoft = Color(ElderlyPalette.ValidSoft)
    val OnValidSoft = Color(ElderlyPalette.OnValidSoft)
    val ExpiringSoft = Color(ElderlyPalette.ExpiringSoft)
    val OnExpiringSoft = Color(ElderlyPalette.OnExpiringSoft)
    val ExpiredSoft = Color(ElderlyPalette.ExpiredSoft)
    val OnExpiredSoft = Color(ElderlyPalette.OnExpiredSoft)
    val UnknownSoft = Color(ElderlyPalette.UnknownSoft)
    val OnUnknownSoft = Color(ElderlyPalette.OnUnknownSoft)
}

/**
 * 适老化大字排版（全部 ≥24sp）：大标题 40sp 粗体、卡片标题 26–28sp 半粗、
 * 正文 24sp；行高按 1.3–1.4 倍放宽，老人阅读不挤行。
 */
private val HealthTypography = Typography(
    displayLarge = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Bold, lineHeight = 64.sp),
    displayMedium = TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Bold, lineHeight = 56.sp),
    displaySmall = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, lineHeight = 48.sp),
    headlineLarge = TextStyle(fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold, lineHeight = 48.sp),
    headlineMedium = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp),
    headlineSmall = TextStyle(fontSize = ElderlySizes.CardTitleText, fontWeight = FontWeight.Bold, lineHeight = 36.sp),
    titleLarge = TextStyle(fontSize = ElderlySizes.CardTitleText, fontWeight = FontWeight.Bold, lineHeight = 36.sp),
    titleMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp),
    titleSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp),
    bodyLarge = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Normal, lineHeight = 34.sp),
    bodyMedium = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Normal, lineHeight = 32.sp),
    bodySmall = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Normal, lineHeight = 30.sp),
    labelLarge = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp),
    labelMedium = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Medium, lineHeight = 32.sp),
    labelSmall = TextStyle(fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Medium, lineHeight = 30.sp),
)

/**
 * iPhone 健康风格浅色配色：iOS 分组浅灰背景 #F2F2F7 + 纯白卡片；
 * 主色用品牌 Teal（胶囊主色 #047F92），健康红玫瑰 #BE123C 用于识别语义；
 * surfaceContainer 系列一并覆盖为白/灰，避免 M3 默认紫色调到弹窗与菜单底色里。
 */
private val HealthLightColors = lightColorScheme(
    primary = Color(ElderlyPalette.Primary),
    onPrimary = Color(ElderlyPalette.OnPrimary),
    primaryContainer = Color(ElderlyPalette.PrimaryContainer),
    onPrimaryContainer = Color(ElderlyPalette.OnPrimaryContainer),
    secondary = Color(ElderlyPalette.Rose),
    onSecondary = Color(ElderlyPalette.OnRose),
    secondaryContainer = Color(ElderlyPalette.RoseSoft),
    onSecondaryContainer = Color(ElderlyPalette.OnRoseSoft),
    tertiary = Color(ElderlyPalette.Valid),
    onTertiary = Color(ElderlyPalette.OnValid),
    tertiaryContainer = Color(ElderlyPalette.ValidSoft),
    onTertiaryContainer = Color(ElderlyPalette.OnValidSoft),
    background = Color(ElderlyPalette.Background),
    onBackground = Color(ElderlyPalette.OnSurface),
    surface = Color(ElderlyPalette.Surface),
    onSurface = Color(ElderlyPalette.OnSurface),
    surfaceVariant = Color(ElderlyPalette.SurfaceVariant),
    onSurfaceVariant = Color(ElderlyPalette.OnSurfaceVariant),
    surfaceTint = Color(ElderlyPalette.Surface),
    surfaceBright = Color(ElderlyPalette.Surface),
    surfaceDim = Color(ElderlyPalette.SurfaceVariant),
    surfaceContainerLowest = Color(ElderlyPalette.Surface),
    surfaceContainerLow = Color(ElderlyPalette.Surface),
    surfaceContainer = Color(ElderlyPalette.Surface),
    surfaceContainerHigh = Color(ElderlyPalette.Surface),
    surfaceContainerHighest = Color(ElderlyPalette.Surface),
    outline = Color(ElderlyPalette.Outline),
    outlineVariant = Color(ElderlyPalette.Separator),
    error = Color(ElderlyPalette.Error),
    onError = Color(ElderlyPalette.OnExpired),
    errorContainer = Color(ElderlyPalette.ExpiredSoft),
    onErrorContainer = Color(ElderlyPalette.OnExpiredSoft),
    scrim = Color(0xFF000000),
)

@Composable
fun ElderlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HealthLightColors,
        typography = HealthTypography,
        content = content,
    )
}
