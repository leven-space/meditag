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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.LocalElderlyViewportHeight
import com.meditag.presentation.theme.ElderlyColors

/**
 * 录入页（iPhone 健康「详情 + 编辑表单」结构）：
 * 左栏是 AI 实时取景采集（语音引导、框内达标自动拍照、重复面拦截）或识别入口卡片，
 * 右栏是表单卡（药品名称 + 日期并排 + 确认入库）；保存后右栏切到写标签卡片。
 *
 * 紧凑横屏（高度 < 480dp）改为无滚动两栏：左 39% 取景/AI 卡，右 61% 表单；字号与 64dp 主按钮不缩。
 * [viewfinder] 由 app 层注入 CameraX 预览 + 帧分析 + 拍照实现；presentation 只画取景框叠层与控制按钮。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBack: () -> Unit,
    viewfinder: @Composable (Modifier, EntryViewModel.UiState, EntryViewModel) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    var focusedField by remember { mutableStateOf<EntryField?>(null) }
    val density = LocalDensity.current

    ElderlyScreen(scrollState = scrollState) {
        // 必须在 ElderlyScreen 内容 lambda 内读取：紧凑标记由外层根据可用高度提供
        val compact = LocalElderlyCompact.current
        val viewportHeight = LocalElderlyViewportHeight.current
        if (compact) {
            // 软键盘弹出压低视口时，把当前编辑的字段滚到可视区中间；收起后回到顶部
            LaunchedEffect(viewportHeight, focusedField) {
                if (viewportHeight < COMPACT_KEYBOARD_VIEWPORT_THRESHOLD) {
                    val focused = focusedField ?: return@LaunchedEffect
                    val targetPx = with(density) { (focused.scrollOffset() - viewportHeight / 2f).toPx() }
                    scrollState.scrollTo(targetPx.toInt().coerceAtLeast(0))
                } else if (scrollState.value != 0) {
                    scrollState.scrollTo(0)
                }
            }
        }
        HealthTopBar(title = "录入药品", onBack = onBack)

        if (compact) {
            val bodyHeight = (viewportHeight - COMPACT_VERTICAL_PADDING * 2 - COMPACT_TOPBAR_HEIGHT - COMPACT_SPACING)
                .coerceAtLeast(COMPACT_MIN_BODY_HEIGHT)
            Row(
                modifier = Modifier.fillMaxWidth().height(bodyHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(LEFT_COLUMN_WEIGHT).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.captureMode) {
                        CapturePanel(
                            state = state,
                            viewModel = viewModel,
                            compact = true,
                            modifier = Modifier.fillMaxSize(),
                            viewfinder = viewfinder,
                        )
                    } else {
                        AiCaptureCard(
                            state = state,
                            viewModel = viewModel,
                            compact = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(RIGHT_COLUMN_WEIGHT).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val saved = state.savedMedicine
                    if (saved == null) {
                        MedicineFormCard(
                            state = state,
                            viewModel = viewModel,
                            compact = true,
                            feedback = state.error ?: state.recognitionHint,
                            onFieldFocused = { focusedField = it },
                        )
                    } else {
                        SavedMedicineCard(state = state, viewModel = viewModel, compact = true)
                    }
                }
            }
        } else {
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
                        CapturePanel(
                            state = state,
                            viewModel = viewModel,
                            compact = false,
                            modifier = Modifier.fillMaxWidth().height(CapturePanelHeight),
                            viewfinder = viewfinder,
                        )
                    } else {
                        AiCaptureCard(
                            state = state,
                            viewModel = viewModel,
                            compact = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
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
                        MedicineFormCard(state = state, viewModel = viewModel, compact = false, feedback = null)
                    } else {
                        SavedMedicineCard(state = state, viewModel = viewModel, compact = false)
                    }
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
    compact: Boolean,
    modifier: Modifier = Modifier,
    viewfinder: @Composable (Modifier, EntryViewModel.UiState, EntryViewModel) -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF111316)),
    ) {
        viewfinder(Modifier.fillMaxSize(), state, viewModel)
        CaptureOverlay(state = state, viewModel = viewModel, compact = compact)
    }
}

@Composable
private fun CaptureOverlay(state: EntryViewModel.UiState, viewModel: EntryViewModel, compact: Boolean) {
    val toneColor = when (state.frameTone) {
        FrameTone.NEUTRAL -> Color.White
        FrameTone.GOOD -> ToneGood
        FrameTone.WARN -> ToneWarn
    }
    val frameTop = if (compact) CompactGuideFrameTop else GuideFrameTop
    val frameHeight = if (compact) CompactGuideFrameHeight else GuideFrameHeight
    val hintTop = frameTop + frameHeight + 6.dp

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val frameWidth = maxWidth * GuideFrameWidthRatio
        val frameLeft = (maxWidth - frameWidth) / 2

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

        // 顶部：紧凑模式合并为一条胶囊（面 + 已拍进度），避免窄栏两枚胶囊相撞
        if (compact) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp),
            ) {
                OverlayPill(text = "${state.currentFace.label} · 已拍 ${state.capturedFaces.size} / ${EntryViewModel.MAX_CAPTURE_IMAGES}", compact = true)
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                OverlayPill(text = "第 ${state.currentFaceNumber} 面 · ${state.currentFace.label}")
                OverlayPill(text = "已拍 ${state.capturedFaces.size} / ${EntryViewModel.MAX_CAPTURE_IMAGES}")
            }
        }

        // 框下实时提示（与语音播报同一句文案）
        val hint = state.frameHint
        if (hint != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = hintTop)
                    .padding(horizontal = if (compact) 8.dp else 12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(
                        horizontal = if (compact) 10.dp else 16.dp,
                        vertical = if (compact) 3.dp else 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.capturing) {
                    CircularProgressIndicator(
                        color = toneColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                    )
                }
                Text(
                    text = hint,
                    color = toneColor,
                    fontSize = 24.sp,
                    lineHeight = if (compact) 28.sp else 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (compact) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 底部控制：正常态「拍照 / 跳过 / 重听」，重复态「仍然拍 / 翻到下一面」
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 8.dp else 10.dp),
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
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                ) {
                    HealthPillButton(
                        text = if (compact) "拍照" else "手动拍照",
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
private fun OverlayPill(text: String, compact: Boolean = false) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 4.dp else 6.dp,
            ),
    )
}

@Composable
private fun AiCaptureCard(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    var showCodeDialog by remember { mutableStateOf(false) }

    HealthCard(
        modifier = modifier,
        contentPadding = if (compact) PaddingValues(12.dp) else PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
        ) {
            HealthIconBadge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                glyph = HealthGlyph.Camera,
                badgeSize = if (compact) 48.dp else 56.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI 识别",
                    fontSize = if (compact) 26.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!compact) {
                    Text(
                        text = "语音一步步引导，对准药盒会自动拍照",
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        when {
            state.recognizing -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.height(64.dp),
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 5.dp,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = if (compact) "正在识别…" else "正在分析 ${state.capturedFaces.size} 张照片，请稍候…",
                    fontSize = 24.sp,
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
                text = "条码识别",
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

        if (!compact) {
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
}

@Composable
private fun MedicineFormCard(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    compact: Boolean,
    feedback: String?,
    onFieldFocused: (EntryField) -> Unit = {},
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) {
            PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        } else {
            PaddingValues(horizontal = 18.dp, vertical = 12.dp)
        },
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 0.dp),
    ) {
        if (compact) {
            HealthFormRow(
                label = "药品名称",
                value = state.name,
                onValueChange = viewModel::onNameChange,
                placeholder = "例如 阿托伐他汀",
                onFocus = { onFieldFocused(EntryField.NAME) },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HealthFormRow(
                    label = "生产日期",
                    value = state.productionDate,
                    onValueChange = viewModel::onProductionDateChange,
                    placeholder = "2025-03",
                    dense = true,
                    modifier = Modifier.weight(1f),
                    onFocus = { onFieldFocused(EntryField.DATES) },
                )
                HealthFormRow(
                    label = "有效期至",
                    value = state.expiryDate,
                    onValueChange = viewModel::onExpiryDateChange,
                    placeholder = "2027-03",
                    dense = true,
                    modifier = Modifier.weight(1f),
                    onFocus = { onFieldFocused(EntryField.DATES) },
                )
            }
            if (feedback != null) {
                Text(
                    text = feedback,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (state.error != null) MaterialTheme.colorScheme.error else ElderlyColors.OnValidSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            HealthPillButton(
                text = if (state.saving) "正在保存…" else "确认入库",
                onClick = viewModel::confirmAndSave,
                enabled = !state.saving,
                icon = Icons.Filled.Check,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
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
}

@Composable
private fun SavedMedicineCard(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    compact: Boolean,
) {
    val saved = state.savedMedicine ?: return
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(14.dp) else PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 14.dp),
        ) {
            HealthIconBadge(
                containerColor = ElderlyColors.Valid,
                contentColor = Color.White,
                icon = Icons.Filled.CheckCircle,
                badgeSize = if (compact) 48.dp else 52.dp,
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val message = state.tagWriteMessage
        val error = state.tagWriteError
        if (compact) {
            // 紧凑模式：提示/结果条取代长说明，避免垂直溢出
            when {
                message != null -> HealthBanner(
                    text = message,
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                    icon = Icons.Filled.CheckCircle,
                )
                error != null -> HealthBanner(
                    text = error,
                    containerColor = ElderlyColors.ExpiredSoft,
                    contentColor = ElderlyColors.OnExpiredSoft,
                    icon = Icons.Filled.Warning,
                )
                else -> Text(
                    text = "点下面按钮，把标签靠近手机背面写入",
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                message == null -> HealthPillButton(
                    text = "写入标签",
                    onClick = viewModel::startTagWrite,
                    enabled = state.savedPackId != null,
                    glyph = HealthGlyph.Tag,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (error == null) {
                HealthPillButton(
                    text = "继续录入下一个",
                    onClick = viewModel::clearSaved,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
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
            message?.let {
                HealthBanner(
                    text = it,
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                    icon = Icons.Filled.CheckCircle,
                )
            }
            error?.let {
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
}

/** 取景卡高度与引导框几何（非紧凑模式；与 app 层抽帧 ROI 大致对齐：居中偏上、约 58% 宽）。 */
private val CapturePanelHeight = 300.dp
private const val GuideFrameWidthRatio = 0.58f
private val GuideFrameTop = 52.dp
private val GuideFrameHeight = 116.dp

/** 紧凑横屏（左栏约 316dp 宽 × 259dp 高）：收紧框高并给两行提示留出空间。 */
private val CompactGuideFrameTop = 46.dp
private val CompactGuideFrameHeight = 72.dp

private const val LEFT_COLUMN_WEIGHT = 0.78f
private const val RIGHT_COLUMN_WEIGHT = 1.22f

/** 紧凑录入页可聚焦字段（用于软键盘弹出时自动把字段滚到可视区）。 */
private enum class EntryField(val rowIndex: Int) {
    NAME(0),
    DATES(1),
    ;

    fun scrollOffset(): Dp = 120.dp + 68.dp * rowIndex
}

/** 视口低于该值视为软键盘已弹出（可用区被压缩），触发聚焦字段自动滚动。 */
private val COMPACT_KEYBOARD_VIEWPORT_THRESHOLD = 240.dp

/** 紧凑录入页固定尺寸：视口 - 上下内边距 - 顶栏 - 间距 = 主体高度（1042px ≈ 347dp → 259dp）。 */
private val COMPACT_VERTICAL_PADDING = 8.dp
private val COMPACT_TOPBAR_HEIGHT = 64.dp
private val COMPACT_SPACING = 8.dp
private val COMPACT_MIN_BODY_HEIGHT = 230.dp

/** 取景框达标/需调整色调（在摄像头画面上比主题色更亮，保证可辨识）。 */
private val ToneGood = Color(0xFF8BEFAE)
private val ToneWarn = Color(0xFFFFC46B)
