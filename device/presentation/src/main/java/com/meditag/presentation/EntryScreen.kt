package com.meditag.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthDivider
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.theme.ElderlyColors

/**
 * 录入页（iPhone 健康「详情 + 编辑表单」结构）：
 * 左栏是 AI 实时取景采集（语音引导、框内达标自动拍照、重复面拦截），
 * 右栏是分组表单卡（三行 64dp 输入槽）+ 64dp 确认入库；保存后右栏切到写标签卡片。
 *
 * [viewfinder] 由 app 层注入 CameraX 预览 + 帧分析 + 拍照实现；presentation 只画取景框叠层与控制按钮。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBack: () -> Unit,
    viewfinder: @Composable (Modifier, EntryViewModel.UiState, EntryViewModel) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ElderlyScreen {
        HealthTopBar(title = "录入药品", onBack = onBack)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1.04f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.captureMode) {
                    CapturePanel(state = state, viewModel = viewModel, viewfinder = viewfinder)
                } else {
                    AiCaptureCard(state = state, viewModel = viewModel)
                }
                state.error?.let {
                    HealthBanner(
                        text = it,
                        containerColor = ElderlyColors.ExpiredSoft,
                        contentColor = ElderlyColors.OnExpiredSoft,
                        icon = Icons.Filled.Warning,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(0.96f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val saved = state.savedMedicine
                if (saved == null) {
                    MedicineFormCard(state = state, viewModel = viewModel)
                } else {
                    SavedMedicineCard(state = state, viewModel = viewModel)
                }
            }
        }
    }
}

/** 实时取景卡片：CameraX 预览由 app 层填充，这里叠加引导框、当前面、实时提示与控制按钮。 */
@Composable
private fun CapturePanel(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    viewfinder: @Composable (Modifier, EntryViewModel.UiState, EntryViewModel) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(CapturePanelHeight)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF111316)),
    ) {
        viewfinder(Modifier.fillMaxSize(), state, viewModel)
        CaptureOverlay(state = state, viewModel = viewModel)
    }
}

@Composable
private fun CaptureOverlay(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    val toneColor = when (state.frameTone) {
        FrameTone.NEUTRAL -> Color.White
        FrameTone.GOOD -> ToneGood
        FrameTone.WARN -> ToneWarn
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val frameWidth = maxWidth * GuideFrameWidthRatio
        val frameLeft = (maxWidth - frameWidth) / 2
        val frameTop = GuideFrameTop
        val frameHeight = GuideFrameHeight

        // 框外压暗 + 框线：颜色随判定变化（白=等待，绿=达标，橙=需调整/重复）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = frameLeft.toPx()
            val top = frameTop.toPx()
            val right = left + frameWidth.toPx()
            val bottom = top + frameHeight.toPx()
            val radius = CornerRadius(20.dp.toPx())
            val full = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
            val hole = Path().apply {
                addRoundRect(RoundRect(Rect(left, top, right, bottom), radius))
            }
            val dim = Path().apply { op(full, hole, PathOperation.Difference) }
            drawPath(dim, Color.Black.copy(alpha = 0.30f))
            drawRoundRect(
                color = toneColor,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = radius,
                style = Stroke(width = 4.dp.toPx()),
            )
        }

        // 顶部：当前面 + 已拍进度
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OverlayPill(text = "第 ${state.currentFaceNumber} 面 · ${state.currentFace.label}")
            OverlayPill(
                text = "已拍 ${state.capturedFaces.size} / ${EntryViewModel.MAX_CAPTURE_IMAGES}",
            )
        }

        // 框下实时提示（与语音播报同一句文案）
        val hint = state.frameHint
        if (hint != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HintTop)
                    .padding(horizontal = 12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.capturing) {
                    CircularProgressIndicator(
                        color = toneColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = hint,
                    color = toneColor,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        // 底部控制：正常态「手动拍 / 跳过 / 重听」，重复态「仍然拍 / 翻到下一面」
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            val duplicate = state.duplicate
            if (duplicate != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HealthPillButton(
                        text = "仍然拍",
                        onClick = viewModel::captureDespiteDuplicate,
                        modifier = Modifier.weight(1f),
                        containerColor = ElderlyColors.Rose,
                        contentColor = Color.White,
                    )
                    HealthPillButton(
                        text = "翻到下一面",
                        onClick = viewModel::skipDuplicateFace,
                        modifier = Modifier.weight(1.25f),
                        containerColor = Color.White,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HealthPillButton(
                        text = "手动拍照",
                        onClick = viewModel::requestManualCapture,
                        enabled = !state.capturing,
                        modifier = Modifier.weight(1.15f),
                    )
                    HealthPillButton(
                        text = "跳过这面",
                        onClick = viewModel::skipCurrentFace,
                        enabled = !state.capturing,
                        modifier = Modifier.weight(1f),
                        containerColor = Color.White,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    HealthPillButton(
                        text = "重听",
                        onClick = viewModel::replayGuidance,
                        modifier = Modifier.weight(0.72f),
                        containerColor = Color.White,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayPill(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun AiCaptureCard(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    var showCodeDialog by remember { mutableStateOf(false) }

    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HealthIconBadge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                glyph = HealthGlyph.Camera,
                badgeSize = 56.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI 识别",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "语音一步步引导，对准药盒会自动拍照",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when {
            state.recognizing -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 5.dp,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "正在分析 ${state.capturedFaces.size} 张照片，请稍候…",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            state.capturedFaces.isNotEmpty() -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HealthPillButton(
                    text = "重新识别",
                    onClick = viewModel::recognizeCaptured,
                    modifier = Modifier.weight(1.15f),
                    icon = Icons.Filled.Check,
                )
                HealthPillButton(
                    text = "重新拍摄",
                    onClick = viewModel::startCapture,
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            else -> HealthPillButton(
                text = "开始拍照识别",
                onClick = viewModel::startCapture,
                glyph = HealthGlyph.Camera,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (!state.recognizing) {
            HealthPillButton(
                text = "有包装条码？直接识别",
                onClick = { showCodeDialog = true },
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (showCodeDialog) {
            BarcodeInputDialog(
                onDismiss = { showCodeDialog = false },
                onConfirm = { code ->
                    showCodeDialog = false
                    viewModel.recognizeByCode(code)
                },
            )
        }

        state.recognitionHint?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
    }
}

@Composable
private fun MedicineFormCard(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        HealthFormRow(
            label = "药品名称",
            value = state.name,
            onValueChange = viewModel::onNameChange,
            placeholder = "例如 阿托伐他汀",
        )
        HealthDivider()
        HealthFormRow(
            label = "生产日期",
            value = state.productionDate,
            onValueChange = viewModel::onProductionDateChange,
            placeholder = "如 2025-03",
        )
        HealthDivider()
        HealthFormRow(
            label = "有效期至",
            value = state.expiryDate,
            onValueChange = viewModel::onExpiryDateChange,
            placeholder = "如 2027-03",
        )
        Spacer(Modifier.height(12.dp))
        HealthPillButton(
            text = if (state.saving) "正在保存…" else "确认入库",
            onClick = viewModel::confirmAndSave,
            enabled = !state.saving,
            icon = Icons.Filled.Check,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SavedMedicineCard(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    val saved = state.savedMedicine ?: return
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HealthIconBadge(
                containerColor = ElderlyColors.Valid,
                contentColor = Color.White,
                icon = Icons.Filled.CheckCircle,
                badgeSize = 52.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "已保存",
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = saved.name,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            text = "下一步：把 NFC 贴纸贴到药盒上，点下面按钮后靠近手机写入",
            fontSize = 24.sp,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            state.awaitingTagWrite -> HealthBanner(
                text = "请把标签靠近手机背面…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )

            state.bindingTag -> HealthBanner(
                text = "正在绑定标签…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )

            else -> HealthPillButton(
                text = "写入标签",
                onClick = viewModel::startTagWrite,
                enabled = state.savedPackId != null,
                glyph = HealthGlyph.Tag,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.tagWriteMessage?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
        state.tagWriteError?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        HealthPillButton(
            text = "继续录入下一个",
            onClick = viewModel::clearSaved,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 取景卡高度与引导框几何（与 app 层抽帧 ROI 大致对齐：居中偏上、约 58% 宽）。 */
private val CapturePanelHeight = 300.dp
private const val GuideFrameWidthRatio = 0.58f
private val GuideFrameTop = 52.dp
private val GuideFrameHeight = 116.dp
private val HintTop = 174.dp

/** 取景框达标/需调整色调（在摄像头画面上比主题色更亮，保证可辨识）。 */
private val ToneGood = Color(0xFF8BEFAE)
private val ToneWarn = Color(0xFFFFC46B)
