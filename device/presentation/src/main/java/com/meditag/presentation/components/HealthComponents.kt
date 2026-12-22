package com.meditag.presentation.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes
import com.meditag.presentation.theme.PrimaryButtonBrush

/**
 * iPhone 健康风格自绘字形：胶囊、相机、感应波纹（NFC）、喇叭、标签。
 * 用 Canvas 画，不额外引入 material-icons-extended 依赖；尺寸随容器缩放。
 */
enum class HealthGlyph { Capsule, Camera, Contactless, Speaker, Tag, Mic }

@Composable
fun HealthGlyphIcon(
    glyph: HealthGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    Canvas(modifier.size(size)) {
        val side = this.size.minDimension
        val ox = (this.size.width - side) / 2f
        val oy = (this.size.height - side) / 2f
        fun p(x: Float, y: Float) = Offset(ox + side * x, oy + side * y)
        val line = Stroke(
            width = side * 0.085f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        when (glyph) {
            HealthGlyph.Capsule -> rotate(-45f, pivot = p(0.5f, 0.5f)) {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.14f, 0.33f),
                    size = Size(side * 0.72f, side * 0.34f),
                    cornerRadius = CornerRadius(side * 0.17f, side * 0.17f),
                    style = line,
                )
                drawLine(tint, p(0.5f, 0.34f), p(0.5f, 0.66f), strokeWidth = line.width, cap = StrokeCap.Round)
            }

            HealthGlyph.Camera -> {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.1f, 0.32f),
                    size = Size(side * 0.8f, side * 0.54f),
                    cornerRadius = CornerRadius(side * 0.14f, side * 0.14f),
                    style = line,
                )
                drawCircle(
                    color = tint,
                    radius = side * 0.15f,
                    center = p(0.5f, 0.59f),
                    style = line,
                )
                val bump = Path().apply {
                    moveTo(p(0.36f, 0.32f).x, p(0.36f, 0.32f).y)
                    lineTo(p(0.41f, 0.21f).x, p(0.41f, 0.21f).y)
                    lineTo(p(0.59f, 0.21f).x, p(0.59f, 0.21f).y)
                    lineTo(p(0.64f, 0.32f).x, p(0.64f, 0.32f).y)
                }
                drawPath(bump, tint, style = line)
            }

            HealthGlyph.Contactless -> {
                drawCircle(tint, radius = side * 0.06f, center = p(0.24f, 0.5f))
                listOf(0.2f, 0.35f, 0.5f).forEach { r ->
                    drawArc(
                        color = tint,
                        startAngle = -52f,
                        sweepAngle = 104f,
                        useCenter = false,
                        topLeft = p(0.24f - r, 0.5f - r),
                        size = Size(side * 2 * r, side * 2 * r),
                        style = line,
                    )
                }
            }

            HealthGlyph.Speaker -> {
                val body = Path().apply {
                    moveTo(p(0.14f, 0.4f).x, p(0.14f, 0.4f).y)
                    lineTo(p(0.32f, 0.4f).x, p(0.32f, 0.4f).y)
                    lineTo(p(0.5f, 0.24f).x, p(0.5f, 0.24f).y)
                    lineTo(p(0.5f, 0.76f).x, p(0.5f, 0.76f).y)
                    lineTo(p(0.32f, 0.6f).x, p(0.32f, 0.6f).y)
                    lineTo(p(0.14f, 0.6f).x, p(0.14f, 0.6f).y)
                    close()
                }
                drawPath(body, tint)
                listOf(0.18f, 0.34f).forEach { r ->
                    drawArc(
                        color = tint,
                        startAngle = -45f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = p(0.46f - r, 0.5f - r),
                        size = Size(side * 2 * r, side * 2 * r),
                        style = line,
                    )
                }
            }

            HealthGlyph.Tag -> rotate(45f, pivot = p(0.5f, 0.5f)) {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.25f, 0.25f),
                    size = Size(side * 0.5f, side * 0.5f),
                    cornerRadius = CornerRadius(side * 0.12f, side * 0.12f),
                    style = line,
                )
                drawCircle(tint, radius = side * 0.055f, center = p(0.36f, 0.36f))
            }

            HealthGlyph.Mic -> {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.38f, 0.12f),
                    size = Size(side * 0.24f, side * 0.42f),
                    cornerRadius = CornerRadius(side * 0.12f, side * 0.12f),
                    style = line,
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = p(0.26f, 0.28f),
                    size = Size(side * 0.48f, side * 0.46f),
                    style = line,
                )
                drawLine(
                    tint,
                    p(0.5f, 0.74f),
                    p(0.5f, 0.88f),
                    strokeWidth = line.width,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    tint,
                    p(0.34f, 0.88f),
                    p(0.66f, 0.88f),
                    strokeWidth = line.width,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/** 彩色圆形图标徽章（Health 分类图标样式）：实色圆底 + 白色字形/图标。 */
@Composable
fun HealthIconBadge(
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    badgeSize: Dp = ElderlySizes.IconBadgeSize,
    glyph: HealthGlyph? = null,
    icon: ImageVector? = null,
) {
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            glyph != null -> HealthGlyphIcon(glyph, contentColor, size = badgeSize * 0.56f)
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(badgeSize * 0.56f),
            )
        }
    }
}

/**
 * 白色 R20 卡片（清砚语言：浅蓝灰 1dp 细描边 + 极轻投影，在雾蓝灰分组底上勾勒层次）。
 * 嵌套在弹层/彩色容器里的子卡可显式传 [border] = null 或 [shadowElevation] = 0.dp 保持扁平。
 */
@Composable
fun HealthCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(ElderlySizes.CardPadding),
    onClick: (() -> Unit)? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    shadowElevation: Dp = 2.dp,
    border: BorderStroke? = BorderStroke(1.dp, ElderlyColors.CardBorder),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(ElderlySizes.CardRadius)
    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = color,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
            content = inner,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
            content = inner,
        )
    }
}

/** 页面顶部栏：可选 64dp 圆形返回钮 + 大标题 + 副标题 + 尾部插槽。 */
@Composable
fun HealthTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val compact = LocalElderlyCompact.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) {
            HealthBackButton(onClick = onBack)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = if (compact) 32.sp else ElderlySizes.TitleText,
                fontWeight = FontWeight.Bold,
                lineHeight = if (compact) 38.sp else 46.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 64dp 白色胶囊返回钮（← 主页）：iOS 导航返回样式，带文字对老人更明确。 */
@Composable
fun HealthBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(ElderlySizes.ButtonHeight),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, ElderlyColors.CardBorder),
    ) {
        Row(
            modifier = Modifier.height(ElderlySizes.ButtonHeight).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "主页",
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 64dp 白色圆形图标按钮（设置），可点区域满足适老化下限。 */
@Composable
fun HealthCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(ElderlySizes.IconButtonSize),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, ElderlyColors.CardBorder),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

/** iOS 胶囊主按钮：64dp 高、全圆角、24sp 半粗体，可带自绘字形或矢量图标。 */
@Composable
fun HealthPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    glyph: HealthGlyph? = null,
    icon: ImageVector? = null,
    height: Dp = ElderlySizes.ButtonHeight,
) {
    val compact = LocalElderlyCompact.current
    val foreground = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val buttonShape = RoundedCornerShape(ElderlySizes.ControlRadius)
    // 清砚语言：默认主操作使用医疗蓝纵向微渐变；显式传入语义色（成功/危险等）时保持实色。
    val usePrimaryGradient = enabled && containerColor == MaterialTheme.colorScheme.primary
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(height)
            .then(if (usePrimaryGradient) Modifier.background(PrimaryButtonBrush, buttonShape) else Modifier),
        shape = buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (usePrimaryGradient) Color.Transparent else containerColor,
            contentColor = contentColor,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 16.dp),
    ) {
        if (glyph != null) {
            HealthGlyphIcon(glyph, foreground, size = if (compact) 22.dp else 26.dp)
            Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(if (compact) 22.dp else 26.dp))
            Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
        }
        Text(
            text = text,
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 柔和语义提示条：浅色底 + 深色文字 + 图标（对应 Health 的 Highlight 卡）。 */
@Composable
fun HealthBanner(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    glyph: HealthGlyph? = null,
) {
    val compact = LocalElderlyCompact.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
            .background(containerColor)
            .padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (glyph != null) {
            HealthGlyphIcon(glyph, contentColor, size = 26.dp)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(26.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.Medium,
            lineHeight = if (compact) 28.sp else 32.sp,
        )
    }
}

/** 健康圆环：底槽 + 状态色圆弧，中心放状态图标（对应 Health 的 Activity Ring）。 */
@Composable
fun HealthRing(
    color: Color,
    modifier: Modifier = Modifier,
    ringSize: Dp = 108.dp,
    strokeWidth: Dp = 12.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2f
            val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 359.9f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
        }
        content()
    }
}

/** 分组表单行：左侧标签 + 右侧圆角输入槽，行高 64dp（适老化触控下限）。 */
@Composable
fun HealthFormRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    dense: Boolean = false,
    onFocus: (() -> Unit)? = null,
    labelWidth: Dp? = null,
    fieldHeight: Dp = ElderlySizes.FieldHeight,
    fieldRadius: Dp = ElderlySizes.ControlRadius,
    fieldPadding: Dp = if (dense) 8.dp else 16.dp,
    /** 输入框右侧的尾部操作（如日期选择日历按钮），触控目标自行保证 ≥48dp。 */
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(fieldHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp),
    ) {
        Text(
            text = label,
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = if (labelWidth != null) Modifier.width(labelWidth) else Modifier,
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .weight(1f)
                .height(fieldHeight)
                .then(
                    if (onFocus != null) {
                        Modifier.onFocusChanged { if (it.isFocused) onFocus() }
                    } else {
                        Modifier
                    },
                ),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(fieldRadius))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, ElderlyColors.CardBorder, RoundedCornerShape(fieldRadius))
                        .padding(horizontal = fieldPadding),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = ElderlySizes.BodyText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        trailing?.invoke()
    }
}

/** 卡片内分隔线（1dp 浅灰，不贴边）。 */
@Composable
fun HealthDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** 读取中卡片（识别页 / 药箱页共用）。 */
@Composable
fun HealthLoadingCard(text: String, compact: Boolean) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 5.dp,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = text,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 读取失败卡片（识别页 / 药箱页共用）。 */
@Composable
fun HealthErrorCard(
    title: String,
    message: String,
    compact: Boolean,
    onRetry: () -> Unit,
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HealthIconBadge(
                containerColor = ElderlyColors.Expired,
                contentColor = Color.White,
                icon = Icons.Filled.Warning,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = message,
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HealthPillButton(
            text = "重新读取",
            onClick = onRetry,
            icon = Icons.Filled.Refresh,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 过期状态视觉映射（单一来源）：识别页用长文案，药箱用短标签。 */
data class ExpiryStatusVisual(
    val shortLabel: String,
    val longLabel: String,
    val icon: ImageVector,
    val solid: Color,
    val soft: Color,
    val onSoft: Color,
)

fun expiryStatusVisual(status: ExpiryStatus): ExpiryStatusVisual = when (status) {
    ExpiryStatus.VALID -> ExpiryStatusVisual(
        shortLabel = "放心用",
        longLabel = "可以放心使用",
        icon = Icons.Filled.CheckCircle,
        solid = ElderlyColors.Valid,
        soft = ElderlyColors.ValidSoft,
        onSoft = ElderlyColors.OnValidSoft,
    )

    ExpiryStatus.EXPIRING -> ExpiryStatusVisual(
        shortLabel = "快到期",
        longLabel = "快到期，请优先使用",
        icon = Icons.Filled.DateRange,
        solid = ElderlyColors.Expiring,
        soft = ElderlyColors.ExpiringSoft,
        onSoft = ElderlyColors.OnExpiringSoft,
    )

    ExpiryStatus.EXPIRED -> ExpiryStatusVisual(
        shortLabel = "已过期",
        longLabel = "已过期，请勿服用",
        icon = Icons.Filled.Warning,
        solid = ElderlyColors.Expired,
        soft = ElderlyColors.ExpiredSoft,
        onSoft = ElderlyColors.OnExpiredSoft,
    )

    ExpiryStatus.UNKNOWN -> ExpiryStatusVisual(
        shortLabel = "日期不明",
        longLabel = "日期不清楚，请家人核对",
        icon = Icons.Filled.Info,
        solid = ElderlyColors.Unknown,
        soft = ElderlyColors.UnknownSoft,
        onSoft = ElderlyColors.OnUnknownSoft,
    )
}

/** 应用内全屏遮罩的统一背景：压暗 + 系统栏/刘海安全区（弹窗与面板共用）。 */
@Composable
fun Modifier.healthOverlayBackdrop(alpha: Float = 0.35f): Modifier = this
    .fillMaxSize()
    .background(Color.Black.copy(alpha = alpha))
    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

/** 悬浮在相机画面上的白色标题胶囊（录入页 / 扫码面板共用）。 */
@Composable
fun HealthFloatingTitlePill(
    text: String,
    fontSize: Int,
    lineHeight: Int,
    verticalPadding: Int,
    color: Color = Color.White.copy(alpha = 0.92f),
) {
    Surface(
        shape = CircleShape,
        color = color,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
    ) {
        Text(
            text = text,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = lineHeight.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = verticalPadding.dp),
        )
    }
}

/**
 * 应用内全屏遮罩面板（说明书 / 识别结果共用）：标题栏 + 可滚动内容 + 底部按钮栏。
 * 紧凑横屏（高度 < 480dp）压缩外边距、标题栏与块间距，把更多高度留给可滚动内容；
 * 同时在面板内部提供 [LocalElderlyCompact]，让横幅/按钮等子组件自动采用紧凑留白。
 */
@Composable
fun HealthOverlayPanel(
    title: String,
    onClose: () -> Unit,
    footer: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 宽屏（≥ [ElderlySizes.OverlayTwoPaneMinWidth]）时显示在主内容右侧的第二栏；
     * 为 null 或窄屏时退化为单栏滚动。两栏各自独立滚动，避免整页纵向堆叠遮挡关键信息。
     */
    sideContent: (@Composable ColumnScope.() -> Unit)? = null,
    /**
     * 侧栏是否由弹层提供整体滚动。需要「固定 Tab 头 + 内容区自己滚动」的页面传 false，
     * 并在 [sideContent] 内部使用固定头部 + weight(1f).verticalScroll。
     */
    sideScrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(
        modifier = modifier.healthOverlayBackdrop(),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxHeight < ElderlySizes.COMPACT_HEIGHT_THRESHOLD_DP.dp
        val paneMaxWidth = maxWidth
        CompositionLocalProvider(LocalElderlyCompact provides compact) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (compact) 8.dp else 12.dp,
                        vertical = if (compact) 4.dp else 8.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(ElderlySizes.CardRadius),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                horizontal = if (compact) 14.dp else 16.dp,
                                vertical = if (compact) 6.dp else 12.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(
                                    if (compact) ElderlySizes.CompactOverlayHeaderHeight else ElderlySizes.ButtonHeight,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = title,
                                fontSize = ElderlySizes.CardTitleText,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .clickable(onClick = onClose)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "关闭",
                                    fontSize = ElderlySizes.BodyText,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        val side = sideContent
                        if (side != null && paneMaxWidth >= ElderlySizes.OverlayTwoPaneMinWidth) {
                            // 宽屏双栏：主内容与侧栏各自滚动，关键信息不再被长 QA/说明书挤出可视区
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
                                    content = content,
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(1.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant),
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .then(
                                            if (sideScrollable) {
                                                Modifier.verticalScroll(rememberScrollState())
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
                                    content = side,
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
                            ) {
                                Box(modifier = Modifier.widthIn(max = ElderlySizes.ContentMaxWidth)) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
                                        content = content,
                                    )
                                }
                                // 窄屏退化为单栏时，侧栏内容顺序接在主内容之后，不丢失 QA/依据/说明书
                                side?.invoke(this)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            content = footer,
                        )
                    }
                }
            }
        }
    }
}

/** 说明书要点分区（说明书全屏面板与识别结果页共用）：字段中文名取自领域层单一来源。 */
@Composable
fun HealthInstructionSections(instruction: DrugInstruction, modifier: Modifier = Modifier) {
    val compact = LocalElderlyCompact.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
    ) {
        instructionSections(instruction).forEach { (label, value) ->
            HealthCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = 16.dp,
                    vertical = if (compact) 8.dp else 10.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
            ) {
                Text(
                    text = label,
                    fontSize = ElderlySizes.BodyText,
                    fontWeight = FontWeight.Bold,
                    color = ElderlyColors.OnPrimarySoft,
                )
                Text(
                    text = value,
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = if (compact) 30.sp else 32.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 说明书要点按固定顺序取非空字段。 */
internal fun instructionSections(instruction: DrugInstruction): List<Pair<String, String>> =
    DrugInstruction.CONTENT_FIELDS.mapNotNull { key ->
        instruction.field(key)?.takeIf { it.isNotBlank() }?.let { DrugInstruction.CONTENT_LABELS.getValue(key) to it }
    }
