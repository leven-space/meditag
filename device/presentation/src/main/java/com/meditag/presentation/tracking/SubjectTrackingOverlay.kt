package com.meditag.presentation.tracking

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.tracking.SubjectTrackState
import com.meditag.presentation.theme.ElderlyColors

/**
 * 主体动态追踪框（设计文档 §5.4），只在 AI 采集态挂载于全屏相机之上。
 *
 * 高频坐标来自 [SubjectTrackingController.subject] 的独立 StateFlow，仅本组件订阅，
 * 不触碰 EntryViewModel.UiState，因此 20fps 的框移动不会触发采集 Overlay/表单重组。
 *
 * 视觉状态：LOCKED 堇紫实线框 + 角强调；STABLE 加深绿；LOST 灰蓝虚线 + 提示胶囊；
 * SEARCHING 或无主体时不绘制（由 CaptureGuidanceOverlay 的静态引导框表达）。
 * 所有颜色取 [ElderlyColors] 单一来源，实色底白字均通过 4.5:1 对比度门禁。
 * 本组件不消费触摸，点按种子由 PreviewView 层统一处理。
 */
@Composable
fun SubjectTrackingOverlay(
    controller: SubjectTrackingController,
    modifier: Modifier = Modifier,
) {
    val subject by controller.subject.collectAsStateWithLifecycle()
    val current = subject ?: return
    if (current.state == SubjectTrackState.SEARCHING) return

    val stateColor = when (current.state) {
        SubjectTrackState.LOCKED -> ElderlyColors.Recognize
        SubjectTrackState.STABLE -> ElderlyColors.Valid
        SubjectTrackState.LOST -> ElderlyColors.Unknown
        SubjectTrackState.SEARCHING -> ElderlyColors.Recognize
    }
    val statusText = when (current.state) {
        SubjectTrackState.LOCKED -> "已锁定"
        SubjectTrackState.STABLE -> "稳定追踪中"
        SubjectTrackState.LOST -> "未跟上，请点按药盒"
        SubjectTrackState.SEARCHING -> ""
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val labelGapPx = with(density) { LABEL_GAP_DP.dp.toPx() }
        val topReservedPx = with(density) { TOP_RESERVED_DP.dp.toPx() }
        val sideMarginPx = with(density) { SIDE_MARGIN_DP.dp.toPx() }
        val containerWPx = with(density) { maxWidth.toPx().toInt() }
        val containerHPx = with(density) { maxHeight.toPx().toInt() }
        var pillSize by remember { mutableStateOf(IntSize.Zero) }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val points = current.corners.map { Offset(it.x * w, it.y * h) }
            if (points.size != 4) return@Canvas

            val quadPath = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1..3) lineTo(points[i].x, points[i].y)
                close()
            }
            val isLost = current.state == SubjectTrackState.LOST
            val dashEffect = if (isLost) {
                PathEffect.dashPathEffect(floatArrayOf(DASH_ON_PX, DASH_OFF_PX), 0f)
            } else {
                null
            }

            // 白色外晕：在深浅不一的药盒/背景上都能看清彩色框。
            drawPath(
                path = quadPath,
                color = Color.White.copy(alpha = 0.35f),
                style = Stroke(width = HALO_WIDTH_PX, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = quadPath,
                color = stateColor,
                style = Stroke(
                    width = FRAME_WIDTH_PX,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = dashEffect,
                ),
            )

            // 四角强调：沿相邻两条边各画一小段，形成「取景角标」。
            val bracketLength = with(density) { BRACKET_LENGTH_DP.dp.toPx() }
            val bracketWidth = with(density) { BRACKET_WIDTH_DP.dp.toPx() }
            for (i in 0..3) {
                val corner = points[i]
                val neighborIndices = intArrayOf((i + 1) % 4, (i + 3) % 4)
                for (ni in neighborIndices) {
                    val neighbor = points[ni]
                    val dx = neighbor.x - corner.x
                    val dy = neighbor.y - corner.y
                    val edge = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
                    val segment = minOf(bracketLength, edge * 0.28f)
                    val end = Offset(corner.x + dx / edge * segment, corner.y + dy / edge * segment)
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f),
                        start = corner,
                        end = end,
                        strokeWidth = bracketWidth + 4f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = stateColor,
                        start = corner,
                        end = end,
                        strokeWidth = bracketWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // 状态胶囊：优先贴主体上边框外侧；顶部空间不足时由 [SubjectPillPlacer] 翻转进框内，
        // 避免压住 CaptureGuidanceOverlay 顶部的阶段/进度胶囊（真机回归发现的遮挡）。
        if (statusText.isNotEmpty()) {
            val placement = if (pillSize == IntSize.Zero) {
                null
            } else {
                SubjectPillPlacer.plan(
                    centerXN = current.rect.centerX,
                    topN = current.rect.top,
                    pillWidthPx = pillSize.width,
                    pillHeightPx = pillSize.height,
                    containerWidthPx = containerWPx,
                    containerHeightPx = containerHPx,
                    topReservedPx = topReservedPx,
                    edgeGapPx = labelGapPx,
                    sideMarginPx = sideMarginPx,
                )
            }
            Text(
                text = statusText,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .onSizeChanged { pillSize = it }
                    .then(
                        if (placement != null) {
                            Modifier.offset { IntOffset(placement.xPx, placement.yPx) }
                        } else {
                            Modifier
                        },
                    )
                    // 首帧尚未测量，先隐藏避免在 (0,0) 闪一下；测量后按规划位置显示。
                    .alpha(if (placement != null) 1f else 0f)
                    .clip(CircleShape)
                    .background(stateColor)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

private val LABEL_GAP_DP = 8
private val TOP_RESERVED_DP = 80
private val SIDE_MARGIN_DP = 12
private val BRACKET_LENGTH_DP = 30
private val BRACKET_WIDTH_DP = 7
private const val FRAME_WIDTH_PX = 5f
private const val HALO_WIDTH_PX = 10f
private const val DASH_ON_PX = 22f
private const val DASH_OFF_PX = 16f
