package com.meditag.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.capture.RealtimeGuidance
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.tracking.SubjectTrackState
import com.meditag.presentation.components.HealthBackButton
import com.meditag.presentation.components.HealthFloatingTitlePill
import com.meditag.presentation.components.HealthPillButton

/**
 * 视频录制采集浮层（全屏相机之上）：
 * - 顶部：返回 + 标题 + 阶段/倒计时胶囊 + 实时识别状态（药名/效期是否已找到、识别中）；
 * - 中部：与 app 层 `RoiSpec` 对齐的取景框 + 框外压暗；
 * - 底部：主操作（提前完成/重听/重录）+ 一行实时引导语。
 *
 * 所有控件都落在顶/底两个流式 Row 中，不再使用大偏移悬浮胶囊，从结构上避免与取景框互相遮挡。
 */
@Composable
fun CaptureGuidanceOverlay(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    onBack: () -> Unit,
) {
    val toneColor = when (state.frameTone) {
        FrameTone.NEUTRAL -> Color.White
        FrameTone.GOOD -> ToneGood
        FrameTone.WARN -> ToneWarn
    }
    val phase = state.videoPhase

    // 静态引导框交接：动态追踪 LOCKED 后静态框（含压暗）淡出到 0.22，STABLE 完全隐藏，
    // LOST/SEARCHING 恢复为 1 由静态框接管。只订阅低频 phase，高频坐标在 SubjectTrackingOverlay。
    val trackingPhase by viewModel.trackingController.phase.collectAsStateWithLifecycle()
    val guideAlpha by animateFloatAsState(
        targetValue = when (trackingPhase) {
            SubjectTrackState.LOCKED -> GUIDE_ALPHA_LOCKED
            SubjectTrackState.STABLE -> GUIDE_ALPHA_HIDDEN
            SubjectTrackState.SEARCHING,
            SubjectTrackState.LOST,
            -> GUIDE_ALPHA_FULL
        },
        animationSpec = tween(GUIDE_FADE_MS),
        label = "staticGuideAlpha",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // 框外压暗 + 框线：比例必须与 app 层 RoiSpec 保持一致
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = guideAlpha },
        ) {
            val left = size.width * GUIDE_LEFT
            val top = size.height * GUIDE_TOP
            val right = size.width * GUIDE_RIGHT
            val bottom = size.height * GUIDE_BOTTOM
            val dim = Color.Black.copy(alpha = 0.28f)
            drawRect(dim, Offset(0f, 0f), Size(size.width, top))
            drawRect(dim, Offset(0f, bottom), Size(size.width, size.height - bottom))
            drawRect(dim, Offset(0f, top), Size(left, bottom - top))
            drawRect(dim, Offset(right, top), Size(size.width - right, bottom - top))
            drawRoundRect(
                color = toneColor,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = CornerRadius(20.dp.toPx()),
                style = Stroke(width = 4.dp.toPx()),
            )
        }

        // 顶部流式状态条：右侧预留补光灯按钮位
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthBackButton(onClick = onBack)
            HealthFloatingTitlePill(
                text = "录入药品",
                fontSize = 30,
                lineHeight = 36,
                verticalPadding = 10,
                color = FloatingCardColor,
            )
            OverlayPill(text = phasePillText(state))
            RealtimeStatusChips(state.realtime, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(TORCH_RESERVE_WIDTH))
        }

        // 底部流式操作条：按钮 + 一行引导语（由实时识别目标/画面质量驱动）
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (phase != VideoPhase.FINISHING) {
                HealthPillButton(
                    text = "提前完成",
                    onClick = viewModel::finishVideoCapture,
                    enabled = state.videoRecording,
                )
                HealthPillButton(
                    text = "重听",
                    onClick = viewModel::replayGuidance,
                    containerColor = FloatingCardColor,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                HealthPillButton(
                    text = "重录",
                    onClick = viewModel::restartVideoCapture,
                    enabled = state.videoRecording,
                    containerColor = FloatingCardColor,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
            val hint = state.frameHint
            if (hint != null && phase != VideoPhase.FINISHING) {
                // 剩余空间由 Box 占据，提示胶囊按内容宽度包裹并贴右，避免背景被拉成整条大黑条
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = hint,
                        color = toneColor,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 顶栏实时识别状态：识别中转圈 + 药名/效期找到标记；无实时状态（如收尾中）不占位。 */
@Composable
private fun RealtimeStatusChips(realtime: RealtimeGuidance?, modifier: Modifier = Modifier) {
    if (realtime == null) {
        Spacer(modifier)
        return
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (realtime.inflight) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "识别中",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        FoundStatusChip(label = "药名", found = realtime.nameFound)
        FoundStatusChip(label = "效期", found = realtime.expiryFound)
    }
}

@Composable
private fun FoundStatusChip(label: String, found: Boolean) {
    Text(
        text = if (found) "$label ✓" else label,
        color = if (found) ToneGood else Color.White.copy(alpha = 0.78f),
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun OverlayPill(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

private fun phasePillText(state: EntryViewModel.UiState): String = when (state.videoPhase) {
    VideoPhase.HOLD_FRONT -> state.holdCountdownSeconds?.let { "正面 · 停 $it 秒" } ?: "正面 · 准备"
    VideoPhase.ROTATE -> "转一圈 · 剩 ${state.phaseRemainingSeconds} 秒"
    VideoPhase.HOLD_BACK -> state.holdCountdownSeconds?.let { "背面 · 停 $it 秒" } ?: "背面 · 准备"
    VideoPhase.FINISHING -> "正在处理…"
}

/** 取景框达标/需调整色调（在摄像头画面上比主题色更亮，保证可辨识）。 */
private val ToneGood = Color(0xFF8BEFAE)
private val ToneWarn = Color(0xFFFFC46B)

/** 顶栏右侧为补光灯悬浮按钮预留的宽度。 */
private val TORCH_RESERVE_WIDTH = 60.dp

/** 采集态引导框比例（相对全屏取景视口；必须与 app 层 RoiSpec.RoiSpec 保持一致）。 */
private const val GUIDE_LEFT = 0.25f
private const val GUIDE_RIGHT = 0.75f
private const val GUIDE_TOP = 0.25f
private const val GUIDE_BOTTOM = 0.72f

/** 静态引导框随主体追踪相位交接的透明度与淡出时长。 */
private const val GUIDE_ALPHA_FULL = 1f
private const val GUIDE_ALPHA_LOCKED = 0.22f
private const val GUIDE_ALPHA_HIDDEN = 0f
private const val GUIDE_FADE_MS = 220
