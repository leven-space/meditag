package com.meditag.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.theme.ElderlyPalette

/**
 * 方案 B「清砚」版式常量：雾蓝灰底、白色 R20 细描边卡片、R14 控件与微渐变主按钮。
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

    /** 全局语音助手悬浮球直径：高于普通触控下限，老人在横屏药箱上一眼可见。 */
    val AssistantBallSize = 76.dp

    /** 全局语音助手面板宽度上限（横屏右侧大卡，内部消息区滚动）。 */
    val AssistantPanelMaxWidth = 580.dp
    val Spacing = 16.dp
    val Padding = 20.dp
    val VerticalPadding = 16.dp
    val CardPadding = 20.dp
    val CardRadius = 20.dp
    val ControlRadius = 14.dp

    /** 横屏内容最大宽度：超宽设备上居中收窄，避免正文一行排 20 字以上导致串行。 */
    val ContentMaxWidth = 1040.dp

    /** 高度低于该值视为紧凑横屏（如 904×407dp 手机横屏，安全区后约 347dp 可用）：去滚动、压缩留白。 */
    const val COMPACT_HEIGHT_THRESHOLD_DP = 480

    /** 紧凑模式页级垂直内边距与块间距（字号/按钮尺寸不缩）。 */
    val CompactVerticalPadding = 8.dp
    val CompactSpacing = 8.dp
    val CompactPadding = 12.dp

    /** 紧凑横屏遮罩标题栏高度（仅标题与文字关闭，主按钮仍保持 64dp）。 */
    val CompactOverlayHeaderHeight = 52.dp

    /** 横屏说明书左侧固定操作栏宽度：右侧可滚动内容吃满剩余宽度与全部高度。 */
    val LandscapeSidebarWidth = 232.dp

    /** 全屏弹层启用主/侧双栏的最小宽度（固定横屏药箱通常满足；窄窗口/分屏退化为单栏）。 */
    val OverlayTwoPaneMinWidth = 720.dp
}

/**
 * 方案 B「清砚」语义色：色值来自 domain 层 ElderlyPalette（单一来源），
 * 由 domain 的 ColorContrastTest 守门，presentation 侧不再单独定义色值。
 */
object ElderlyColors {
    val Expired = Color(ElderlyPalette.Expired)
    val Expiring = Color(ElderlyPalette.Expiring)
    val Valid = Color(ElderlyPalette.Valid)
    val Unknown = Color(ElderlyPalette.Unknown)
    val Error = Color(ElderlyPalette.Error)
    val Recognize = Color(ElderlyPalette.Recognize)
    val RecognizeSoft = Color(ElderlyPalette.RecognizeSoft)
    val OnRecognizeSoft = Color(ElderlyPalette.OnRecognizeSoft)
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

    /** 卡片/输入槽细描边（清砚组件语言：白卡 + 浅蓝灰描边）。 */
    val CardBorder = Color(ElderlyPalette.CardBorder)
}

/** 清砚主按钮纵向微渐变（医疗蓝），仅用于默认主操作；自定义语义色按钮仍走实色。 */
val PrimaryButtonBrush: Brush = Brush.verticalGradient(
    colors = listOf(
        Color(ElderlyPalette.PrimaryGradientStart),
        Color(ElderlyPalette.PrimaryGradientEnd),
    ),
)

/** 清砚全局雾蓝灰底的极轻纵向渐变，供根 Surface 使用。 */
val AppBackgroundBrush: Brush = Brush.verticalGradient(
    colors = listOf(
        Color(ElderlyPalette.BackgroundTop),
        Color(ElderlyPalette.BackgroundBottom),
    ),
)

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
 * 方案 B「清砚」浅色配色：雾蓝灰背景 #ECF1F8 + 纯白细描边卡片；
 * 主色医疗蓝 #1268D6，堇紫 #6A48D6 用于「碰一碰识别」语义；
 * surfaceContainer 系列一并覆盖为白/浅蓝灰，避免 M3 默认紫色调到弹窗与菜单底色里。
 */
private val HealthLightColors = lightColorScheme(
    primary = Color(ElderlyPalette.Primary),
    onPrimary = Color(ElderlyPalette.OnPrimary),
    primaryContainer = Color(ElderlyPalette.PrimaryContainer),
    onPrimaryContainer = Color(ElderlyPalette.OnPrimaryContainer),
    secondary = Color(ElderlyPalette.Recognize),
    onSecondary = Color(ElderlyPalette.OnRecognize),
    secondaryContainer = Color(ElderlyPalette.RecognizeSoft),
    onSecondaryContainer = Color(ElderlyPalette.OnRecognizeSoft),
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
