package com.meditag.presentation.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.meditag.presentation.theme.ElderlySizes
import kotlin.math.roundToInt

/**
 * 全局语音助手悬浮球：挂在 MainActivity 根层级、高于四个页面，
 * 点击打开全局助手面板（连续语音对话）。采集全屏态由调用方隐藏。
 *
 * 尺寸固定为 [ElderlySizes.AssistantBallSize]（满足适老 ≥72dp 红线）并带语义描述。
 * 可拖动避让右下角的页面主按钮；位移按当前屏幕尺寸与球尺寸 clamp，
 * 球永远不会被拖出可视区域。单击与拖动由 touch slop 自动区分。
 * 位移只保存在组合内存（跨页面挂载不销毁），重启回到默认右下角。
 */
@Composable
fun GlobalAssistantBall(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val ballPx = with(density) { ElderlySizes.AssistantBallSize.toPx() }
    // 默认位置是右下角（调用方提供 end=20dp/bottom=16dp 外边距）；
    // 相对该锚点只允许向左、向上移动，留出与默认边距一致的安全余量。
    val maxDragXPx = with(density) {
        (configuration.screenWidthDp.dp - ElderlySizes.AssistantBallSize - BALL_MARGIN).toPx()
    }
    val maxDragYPx = with(density) {
        (configuration.screenHeightDp.dp - ElderlySizes.AssistantBallSize - BALL_MARGIN - TOP_SAFE_MARGIN).toPx()
    }
    var dragOffset by remember { mutableStateOf(IntOffset.Zero) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .semantics { contentDescription = "语音助手" }
            .size(ElderlySizes.AssistantBallSize)
            .offset { dragOffset }
            .pointerInput(maxDragXPx, maxDragYPx, ballPx) {
                detectDragGestures { _, dragAmount ->
                    val nextX = (dragOffset.x + dragAmount.x).coerceIn(-maxDragXPx, 0f)
                    val nextY = (dragOffset.y + dragAmount.y).coerceIn(-maxDragYPx, 0f)
                    dragOffset = IntOffset(nextX.roundToInt(), nextY.roundToInt())
                }
            },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 10.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            HealthGlyphIcon(
                glyph = HealthGlyph.Mic,
                tint = MaterialTheme.colorScheme.onPrimary,
                size = 48.dp,
            )
        }
    }
}

private val BALL_MARGIN = 36.dp
private val TOP_SAFE_MARGIN = 24.dp
