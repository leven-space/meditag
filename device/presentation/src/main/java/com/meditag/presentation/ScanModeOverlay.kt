package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.scan.BarcodeKind
import com.meditag.presentation.components.HealthFloatingTitlePill
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors

/**
 * 统一相机内的「扫码模式」叠加层（由旧 [BarcodeScanDialog] 演化，不再是独立 Dialog/相机会话）：
 * 全屏相机由下层 [com.meditag.app.camera.unified.UnifiedCaptureViewfinder] 提供，本组件只画
 * 顶部栏 / 中部扫码框 / 底部结果与操作。读到码先暂存到 [EntryViewModel.UiState.pendingBarcode]，
 * 老人点「开始识别」才发起归纳，避免误扫直接改表单；可一键切回 AI 一体化识别。
 */
@Composable
fun ScanModeOverlay(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    onManualInput: () -> Unit,
) {
    BackHandler { viewModel.closeScanMode() }
    val scanned = state.pendingBarcode

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 顶部流式栏：返回 + 标题；右上角留给取景器的补光灯按钮。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HealthPillButton(
                    text = "返回",
                    onClick = viewModel::closeScanMode,
                    containerColor = FloatingSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                HealthFloatingTitlePill(
                    text = "扫码模式",
                    fontSize = 30,
                    lineHeight = 36,
                    verticalPadding = 10,
                    color = FloatingSurface,
                )
            }

            // 中部弹性区：扫码框在该区居中，尺寸按区域宽高换算，不与顶/底栏重叠。
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (scanned == null) {
                    val frameWidth = maxWidth * SCAN_FRAME_WIDTH_RATIO
                    val frameHeight = maxHeight * SCAN_FRAME_HEIGHT_RATIO
                    Box(
                        modifier = Modifier
                            .size(width = frameWidth, height = frameHeight)
                            .border(4.dp, ScanFrameColor, RoundedCornerShape(20.dp)),
                    )
                }
            }

            // 底部流式区：结果卡/提示 + 操作按钮。
            if (scanned != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = FloatingSurface,
                    tonalElevation = 0.dp,
                    shadowElevation = 4.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "读到：${scanned.text}",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (scanned.kind) {
                                BarcodeKind.TRACE_CODE -> "药品追溯码 · 自动查说明书"
                                BarcodeKind.PRODUCT_CODE -> "商品包装条码"
                                BarcodeKind.OTHER -> "二维码 / 其它码"
                            },
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = ElderlyColors.OnPrimarySoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "把条形码、二维码或 20 位追溯码对准框",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (scanned != null) {
                    HealthPillButton(
                        text = "开始识别",
                        onClick = viewModel::confirmScannedCode,
                        modifier = Modifier.weight(1.2f),
                    )
                    HealthPillButton(
                        text = "重新扫",
                        onClick = viewModel::rescanBarcode,
                        containerColor = FloatingSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    HealthPillButton(
                        text = "AI 自动识别",
                        onClick = viewModel::switchToAiCapture,
                        modifier = Modifier.weight(1.2f),
                    )
                }
                HealthPillButton(
                    text = "手动输入",
                    onClick = onManualInput,
                    containerColor = FloatingSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val FloatingSurface = Color.White.copy(alpha = 0.92f)
private val ScanFrameColor = Color(0xFF6A48D6)

/** 扫码框占中部弹性区的比例（中部已扣除顶部栏与底部操作块高度）。 */
private const val SCAN_FRAME_WIDTH_RATIO = 0.46f
private const val SCAN_FRAME_HEIGHT_RATIO = 0.82f
