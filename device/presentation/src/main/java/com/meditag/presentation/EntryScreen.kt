package com.meditag.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.Pack
import com.meditag.presentation.components.ElderlyDateFormRow
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBackButton
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthDivider
import com.meditag.presentation.components.HealthFloatingTitlePill
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.LocalElderlyViewportHeight
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.tracking.SubjectTrackingOverlay
import com.meditag.presentation.theme.ElderlySizes

/**
 * 录入页（相机优先：全屏取景铺底，识别信息悬浮在相机上，不再左右分栏挤压相机）。
 *
 * - 非采集态：相机实时预览做背景；AI 识别入口卡与药品识别信息表单（药名/日期/确认入库）
 *   作为半透明悬浮卡叠在相机上，识别结果直接显示在相机画面上；
 * - 采集态：隐藏悬浮卡片，全屏相机 + 悬浮顶栏/大引导框/实时提示/底部按钮，相机取景与识别信息最大化；
 * - 扫码、相册导入、说明书、NFC 写标签流程保持不变；确认入库时识别照片随档案一并落盘。
 *
 * [viewfinder] 由 app 层注入 CameraX 预览 + 帧分析 + 拍照实现；presentation 只画取景框叠层与控制按钮。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBack: () -> Unit,
    viewfinder: @Composable (Modifier, EntryViewModel.UiState, EntryViewModel) -> Unit = { _, _, _ -> },
    onImportPhotos: (List<Uri>) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    var focusedField by remember { mutableStateOf<EntryField?>(null) }
    var showCodeDialog by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val instruction = state.instruction
    // 说明书/识别结果全屏遮罩打开时暂停底层相机，避免遮罩下相机空跑；
    // 扫码模式是统一相机内的叠加层（同一会话），不在此隐藏相机。
    val cameraVisible = !(state.showInstruction && instruction != null) &&
        !state.showRecognitionResult

    Box(modifier = Modifier.fillMaxSize()) {
        // 全屏相机铺底（安全区内、圆角）；非采集态只预览，采集态做帧分析
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF111316)),
        ) {
            if (cameraVisible) {
                viewfinder(Modifier.fillMaxSize(), state, viewModel)
            }
            if (state.captureMode) {
                CaptureGuidanceOverlay(state = state, viewModel = viewModel, onBack = onBack)
                // 主体动态追踪框置于静态引导层之上；内部自行订阅高频 StateFlow，无追踪时不绘制。
                SubjectTrackingOverlay(controller = viewModel.trackingController)
            }
            // 扫码模式是统一相机内的叠加层（同一会话），与视频引导互斥。
            if (state.scanMode) {
                ScanModeOverlay(
                    state = state,
                    viewModel = viewModel,
                    onManualInput = {
                        viewModel.closeScanMode()
                        showCodeDialog = true
                    },
                )
            }
        }

        if (!state.captureMode && !state.scanMode) {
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
                EntryTopBar(onBack = onBack, compact = compact)

                // 两栏按内容高度排布，整页由 ElderlyScreen 滚动：
                // 不再写死主体高度，避免紧凑横屏下表单字段与「确认入库」按钮被裁切。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(if (compact) LEFT_COLUMN_WEIGHT else 1.04f),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
                    ) {
                        AiCaptureCard(
                            state = state,
                            viewModel = viewModel,
                            compact = compact,
                            modifier = Modifier.fillMaxWidth(),
                            onImportPhotos = onImportPhotos,
                            onOpenScan = viewModel::openScanMode,
                            onOpenInstruction = viewModel::openInstruction,
                        )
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
                        modifier = Modifier.weight(if (compact) RIGHT_COLUMN_WEIGHT else 0.96f),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
                    ) {
                        if (state.savedPack == null) {
                            MedicineFormCard(
                                state = state,
                                viewModel = viewModel,
                                compact = compact,
                                feedback = if (compact) compactFeedback(state) else null,
                                onFieldFocused = { focusedField = it },
                                onOpenInstruction = viewModel::openInstruction,
                            )
                        } else {
                            SavedMedicineCard(state = state, viewModel = viewModel, compact = compact)
                        }
                    }
                }
            }
        }

        // 全屏遮罩必须挂在页面层，不能放在 HealthCard 内部（会被卡片尺寸约束吃掉）
        if (showCodeDialog) {
            BarcodeInputDialog(
                onDismiss = { showCodeDialog = false },
                onConfirm = { code ->
                    showCodeDialog = false
                    viewModel.recognizeByCode(code)
                },
            )
        }
        if (state.showInstruction && instruction != null) {
            DrugInstructionPanel(
                instruction = instruction,
                loading = state.instructionLoading,
                onClose = viewModel::closeInstruction,
                onRetry = viewModel::retryInstruction,
            )
        }
        if (state.showRecognitionResult) {
            RecognitionResultPanel(
                state = state,
                onClose = viewModel::closeRecognitionResult,
                onConfirmSave = viewModel::confirmAndSave,
                onRetryInstruction = viewModel::retryInstruction,
                onNameChange = viewModel::onNameChange,
                onProductionDateChange = viewModel::onProductionDateChange,
                onExpiryDateChange = viewModel::onExpiryDateChange,
                onTraceCodeChange = viewModel::onTraceCodeChange,
            )
        }
    }
}

/** 识别结果 + 说明书状态单行提示（紧凑横屏与普通布局共用）。 */
private fun statusHint(state: EntryViewModel.UiState, includeError: Boolean): String? = listOfNotNull(
    if (includeError) state.duplicateWarning else null,
    if (includeError) state.error ?: state.recognitionHint else state.recognitionHint,
    if (state.instructionLoading) "正在查说明书…" else state.instructionError,
    if (state.instruction != null) "点开说明书" else null,
).joinToString(" · ").takeIf { it.isNotEmpty() }

/** 紧凑横屏只有一行反馈：识别结果 + 说明书状态，已有说明书时点一下即可重开面板。 */
private fun compactFeedback(state: EntryViewModel.UiState): String? = statusHint(state, includeError = true)

/** 悬浮在相机上的顶部栏：主页胶囊 + 标题胶囊。 */
@Composable
private fun EntryTopBar(onBack: () -> Unit, compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) ElderlySizes.CompactOverlayHeaderHeight else ElderlySizes.ButtonHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HealthBackButton(onClick = onBack)
        HealthFloatingTitlePill(
            text = "录入药品",
            fontSize = if (compact) 32 else 36,
            lineHeight = if (compact) 38 else 46,
            verticalPadding = 8,
            color = FloatingCardColor,
        )
    }
}

@Composable
private fun AiCaptureCard(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onImportPhotos: (List<Uri>) -> Unit,
    onOpenScan: () -> Unit,
    onOpenInstruction: () -> Unit,
) {
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(EntryViewModel.MAX_CAPTURE_IMAGES),
    ) { uris -> if (uris.isNotEmpty()) onImportPhotos(uris) }

    HealthCard(
        modifier = modifier,
        color = FloatingCardColor,
        contentPadding = if (compact) PaddingValues(12.dp) else PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        shadowElevation = 4.dp,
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
                        text = "语音引导转动药盒录一段视频，自动识别药名和有效期",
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
                    text = if (compact) "正在识别…" else "正在分析 ${state.capturedPhotos.size} 帧画面，请稍候…",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            state.capturedPhotos.isNotEmpty() -> Row(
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
                    text = "重新录制",
                    onClick = viewModel::startCapture,
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            else -> HealthPillButton(
                text = "开始录像识别",
                onClick = viewModel::startCapture,
                glyph = HealthGlyph.Camera,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (!state.recognizing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SmallActionButton(text = "扫码", onClick = onOpenScan, modifier = Modifier.weight(1f))
                SmallActionButton(
                    text = "相册",
                    onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!compact) {
            statusHint(state, includeError = false)?.let {
                HealthBanner(
                    text = it,
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                    icon = Icons.Filled.CheckCircle,
                    modifier = Modifier.clickable(onClick = onOpenInstruction),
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
    onOpenInstruction: () -> Unit = {},
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        color = FloatingCardColor,
        contentPadding = if (compact) {
            PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        } else {
            PaddingValues(horizontal = 18.dp, vertical = 12.dp)
        },
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 0.dp),
        shadowElevation = 4.dp,
    ) {
        HealthFormRow(
            label = "药品名称",
            value = state.name,
            onValueChange = viewModel::onNameChange,
            placeholder = "例如 阿托伐他汀",
            onFocus = { onFieldFocused(EntryField.NAME) },
        )
        // 日期行统一带大格日期选择器；紧凑横屏纵向堆叠，避免两列 + 日历按钮把输入区挤没
        if (!compact) HealthDivider()
        ElderlyDateFormRow(
            label = "生产日期",
            value = state.productionDate,
            onValueChange = viewModel::onProductionDateChange,
            placeholder = if (compact) "2025-03" else "如 2025-03",
            dense = compact,
            onFocus = { onFieldFocused(EntryField.DATES) },
        )
        if (!compact) HealthDivider()
        ElderlyDateFormRow(
            label = "有效期至",
            value = state.expiryDate,
            onValueChange = viewModel::onExpiryDateChange,
            placeholder = if (compact) "2027-03" else "如 2027-03",
            dense = compact,
            onFocus = { onFieldFocused(EntryField.DATES) },
        )
        if (!compact) Spacer(Modifier.height(12.dp))
        if (!compact && state.duplicateWarning != null) {
            HealthBanner(
                text = state.duplicateWarning,
                containerColor = ElderlyColors.ExpiringSoft,
                contentColor = ElderlyColors.OnExpiringSoft,
                icon = Icons.Filled.Warning,
            )
        }
        if (compact && feedback != null) {
            Text(
                text = feedback,
                fontSize = 24.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Medium,
                color = when {
                    state.error != null -> MaterialTheme.colorScheme.error
                    state.duplicateWarning != null -> ElderlyColors.OnExpiringSoft
                    else -> ElderlyColors.OnValidSoft
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenInstruction),
            )
        }
        val forceDuplicate = state.duplicateWarning != null
        HealthPillButton(
            text = when {
                state.saving -> "正在保存…"
                forceDuplicate -> "仍然新增一条"
                else -> "确认入库"
            },
            onClick = { viewModel.confirmAndSave(forceDuplicate = forceDuplicate) },
            enabled = !state.saving,
            icon = Icons.Filled.Check,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SavedMedicineCard(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    compact: Boolean,
) {
    val savedDrug = state.savedDrug ?: return
    val savedPack = state.savedPack
    val boards = savedPack?.boards.orEmpty()
    val boundCount = savedPack?.boundBoardCount ?: 0
    val nextBoard = boards.firstOrNull { it.nfcUid.isNullOrBlank() }
    val writingBoard = state.writingBoardId?.let { id -> boards.firstOrNull { it.id == id } }
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        color = FloatingCardColor,
        contentPadding = if (compact) PaddingValues(14.dp) else PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        shadowElevation = 4.dp,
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
                    text = savedDrug.name,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (boards.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "药板数量",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                SmallActionButton(
                    text = "－",
                    onClick = { viewModel.adjustBoardCount(-1) },
                    enabled = state.boardCount > 1 && !state.preparingTag && !state.awaitingTagWrite,
                    modifier = Modifier.width(64.dp),
                )
                Text(
                    text = "${state.boardCount} 板",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(72.dp),
                    textAlign = TextAlign.Center,
                )
                SmallActionButton(
                    text = "＋",
                    onClick = { viewModel.adjustBoardCount(1) },
                    enabled = state.boardCount < Pack.MAX_BOARDS && !state.preparingTag && !state.awaitingTagWrite,
                    modifier = Modifier.width(64.dp),
                )
            }
        } else {
            Text(
                text = "共 ${boards.size} 板，已贴 $boundCount 板",
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        val message = state.tagWriteMessage
        val error = state.tagWriteError
        // 紧凑模式：提示/结果条取代长说明，避免垂直溢出
        if (!compact || (message == null && error == null)) {
            Text(
                text = if (compact) {
                    "点下面按钮，把标签靠近手机背面写入"
                } else {
                    "下一步：按药板数量依次写标签，写完贴到对应药板上"
                },
                fontSize = 24.sp,
                lineHeight = if (compact) 28.sp else 32.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when {
            state.preparingTag -> HealthBanner(
                text = "正在准备药板…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )
            state.awaitingTagWrite -> {
                val label = writingBoard?.let { "第 ${it.index}/${boards.size} 板" } ?: "标签"
                HealthBanner(
                    text = "请把${label}标签靠近手机背面…",
                    containerColor = ElderlyColors.PrimarySoft,
                    contentColor = ElderlyColors.OnPrimarySoft,
                    glyph = HealthGlyph.Contactless,
                )
                HealthPillButton(
                    text = "暂停写标签",
                    onClick = viewModel::pauseTagWrite,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.bindingTag -> HealthBanner(
                text = "正在绑定标签…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )
            else -> {
                val buttonText = when {
                    boards.isEmpty() -> "写入标签"
                    nextBoard != null -> "继续写第 ${nextBoard.index} 板标签"
                    else -> "全部 ${boards.size} 板已写好"
                }
                HealthPillButton(
                    text = buttonText,
                    onClick = viewModel::startTagWrite,
                    enabled = savedPack != null && nextBoard != null || boards.isEmpty(),
                    glyph = HealthGlyph.Tag,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
        if (!compact || error == null) {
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

/** 悬浮卡统一半透明白底：让下方实时相机画面隐约可见，读文字仍保持高对比。 */
internal val FloatingCardColor = Color.White.copy(alpha = 0.88f)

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

/** 次级操作行：52dp 高、22sp 字，保证紧凑横屏一排放得下三个入口。 */
@Composable
private fun SmallActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
