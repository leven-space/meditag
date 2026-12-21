package com.meditag.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.presentation.theme.ElderlySizes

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

/** 白色大圆角卡片（无描边、无阴影，靠分组背景区分层次）。 */
@Composable
fun HealthCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(ElderlySizes.CardPadding),
    onClick: (() -> Unit)? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    shadowElevation: Dp = 0.dp,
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
            content = inner,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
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
) {
    val compact = LocalElderlyCompact.current
    val foreground = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(ElderlySizes.ButtonHeight),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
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

/** 分段圆角进度条（六面采集）：对应 Health 的分段指标条。 */
@Composable
fun HealthSegmentedProgress(
    filled: Int,
    total: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(
                        if (index < filled) color else MaterialTheme.colorScheme.surfaceVariant,
                    ),
            )
        }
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
) {
    Row(
        modifier = modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp),
    ) {
        Text(
            text = label,
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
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
                .height(ElderlySizes.FieldHeight)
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
                        .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = if (dense) 8.dp else 16.dp),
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
    }
}

/** 大号居中输入槽（配对页 6 位数字）：80dp 高、40sp 粗体、宽字距。 */
@Composable
fun HealthCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 10.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        keyboardOptions = keyboardOptions,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.fillMaxWidth().height(80.dp),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 26.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            }
        },
    )
}

/** 品牌徽标：Teal 圆角方块 + 白色胶囊字形（与「感应胶囊」Logo 同构）。 */
@Composable
fun HealthBrandMark(
    modifier: Modifier = Modifier,
    markSize: Dp = 72.dp,
) {
    Box(
        modifier = modifier
            .size(markSize)
            .clip(RoundedCornerShape(markSize * 0.28f))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        HealthGlyphIcon(HealthGlyph.Capsule, Color.White, size = markSize * 0.58f)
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
