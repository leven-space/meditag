package com.meditag.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.scan.BarcodeResult
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBackButton
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthDivider
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.LocalElderlyViewportHeight
import com.meditag.presentation.theme.ElderlyColors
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
    scanViewfinder: @Composable (Modifier, (BarcodeResult) -> Unit, () -> Unit) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    var focusedField by remember { mutableStateOf<EntryField?>(null) }
    var showCodeDialog by remember { mutableStateOf(false) }
    var showScanDialog by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val context = LocalContext.current
    // 结果页语音提问：先申请麦克风权限，允许后再启动 DashScope 流式语音识别
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startQaListening() else viewModel.onQaMicPermissionDenied()
    }
    val instruction = state.instruction
    // 全屏遮罩（扫码/说明书/识别结果）打开时暂停底层相机，避免两个 CameraX 会话互相 unbind
    val cameraVisible = !showScanDialog &&
        !(state.showInstruction && instruction != null) &&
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
                CaptureOverlay(state = state, viewModel = viewModel, onBack = onBack)
            }
        }

        if (!state.captureMode) {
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
                            AiCaptureCard(
                                state = state,
                                viewModel = viewModel,
                                compact = true,
                                modifier = Modifier.fillMaxWidth(),
                                onImportPhotos = onImportPhotos,
                                onOpenScan = { showScanDialog = true },
                                onOpenInstruction = viewModel::openInstruction,
                            )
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
                                    feedback = compactFeedback(state),
                                    onFieldFocused = { focusedField = it },
                                    onOpenInstruction = viewModel::openInstruction,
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
                            AiCaptureCard(
                                state = state,
                                viewModel = viewModel,
                                compact = false,
                                modifier = Modifier.fillMaxWidth(),
                                onImportPhotos = onImportPhotos,
                                onOpenScan = { showScanDialog = true },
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
                            modifier = Modifier.weight(0.96f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val saved = state.savedMedicine
                            if (saved == null) {
                                MedicineFormCard(
                                    state = state,
                                    viewModel = viewModel,
                                    compact = false,
                                    feedback = null,
                                    onOpenInstruction = viewModel::openInstruction,
                                )
                            } else {
                                SavedMedicineCard(state = state, viewModel = viewModel, compact = false)
                            }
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
        if (showScanDialog) {
            BarcodeScanDialog(
                onDismiss = { showScanDialog = false },
                onConfirm = { result ->
                    showScanDialog = false
                    viewModel.onBarcodeScanned(result)
                },
                onManualInput = {
                    showScanDialog = false
                    showCodeDialog = true
                },
                viewfinder = scanViewfinder,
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
                onReplay = viewModel::replayRecognitionSummary,
                onConfirmSave = viewModel::confirmAndSave,
                onRetryInstruction = viewModel::retryInstruction,
                onToggleListening = {
                    when {
                        state.qaListening -> viewModel.stopQaListening()
                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED -> viewModel.startQaListening()
                        else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onAskQuestion = viewModel::askQaQuestion,
            )
        }
    }
}

/** 紧凑横屏只有一行反馈：识别结果 + 说明书状态，已有说明书时点一下即可重开面板。 */
private fun compactFeedback(state: EntryViewModel.UiState): String? {
    val parts = listOfNotNull(
        state.error ?: state.recognitionHint,
        if (state.instructionLoading) "正在查说明书…" else state.instructionError,
        if (state.instruction != null) "点开说明书" else null,
    )
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

/** 悬浮在相机上的顶部栏：主页胶囊 + 标题胶囊（白底半透明，保证在取景画面上可读）。 */
@Composable
private fun EntryTopBar(onBack: () -> Unit, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HealthBackButton(onClick = onBack)
        Surface(
            shape = CircleShape,
            color = FloatingCardColor,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
        ) {
            Text(
                text = "录入药品",
                fontSize = if (compact) 32.sp else ElderlySizes.TitleText,
                fontWeight = FontWeight.Bold,
                lineHeight = if (compact) 38.sp else 46.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * 视频录制悬浮层（叠在全屏相机上）：
 * 顶栏（主页/标题/阶段胶囊）、大引导框（与 FrameRoi.RoiSpec 对齐）、
 * 框下大字倒计时/旋转进度、底部「提前完成/重听/重录」与实时提示。
 */
@Composable
private fun CaptureOverlay(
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
    Box(modifier = Modifier.fillMaxSize()) {
        // 框外压暗 + 框线：白=等待/停稳，绿=旋转达标，橙=需调整
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = size.width * GUIDE_LEFT
            val top = size.height * GUIDE_TOP
            val right = size.width * GUIDE_RIGHT
            val bottom = size.height * GUIDE_BOTTOM
            val radius = CornerRadius(20.dp.toPx())
            val full = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
            val hole = Path().apply {
                addRoundRect(RoundRect(Rect(left, top, right, bottom), radius))
            }
            val dim = Path().apply { op(full, hole, PathOperation.Difference) }
            drawPath(dim, Color.Black.copy(alpha = 0.28f))
            drawRoundRect(
                color = toneColor,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = radius,
                style = Stroke(width = 4.dp.toPx()),
            )
        }

        // 顶部悬浮栏：主页 + 标题 + 阶段/倒计时；右侧留给取景器的补光灯按钮
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthBackButton(onClick = onBack)
            Surface(
                shape = CircleShape,
                color = FloatingCardColor,
                tonalElevation = 0.dp,
                shadowElevation = 4.dp,
            ) {
                Text(
                    text = "录入药品",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
            OverlayPill(text = phasePillText(state))
        }

        // 框下大字倒计时 / 旋转进度：让老人一眼知道「现在停多久、还要转多久」
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (phase) {
                VideoPhase.HOLD_FRONT, VideoPhase.HOLD_BACK -> Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = if (phase == VideoPhase.HOLD_FRONT) "正面朝上" else "背面朝上",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    val countdown = state.holdCountdownSeconds
                    if (countdown != null) {
                        Text(
                            text = "$countdown",
                            color = toneColor,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = "准备",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }

                VideoPhase.ROTATE -> Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "慢慢向右转一圈",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    LinearProgressIndicator(
                        progress = { state.phaseProgress },
                        modifier = Modifier.width(240.dp).height(10.dp).clip(CircleShape),
                        color = toneColor,
                        trackColor = Color.White.copy(alpha = 0.28f),
                    )
                }

                VideoPhase.FINISHING -> Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = toneColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "正在处理视频…",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        // 底部悬浮栏：左侧兜底操作，右侧实时质量提示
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
            Spacer(Modifier.weight(1f))
            val hint = state.frameHint
            if (hint != null && phase != VideoPhase.FINISHING) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = hint,
                        color = toneColor,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun phasePillText(state: EntryViewModel.UiState): String = when (state.videoPhase) {
    VideoPhase.HOLD_FRONT -> state.holdCountdownSeconds?.let { "● 正面 · 停 $it 秒" } ?: "● 正面 · 准备"
    VideoPhase.ROTATE -> "● 转一圈 · 还剩 ${state.phaseRemainingSeconds} 秒"
    VideoPhase.HOLD_BACK -> state.holdCountdownSeconds?.let { "● 背面 · 停 $it 秒" } ?: "● 背面 · 准备"
    VideoPhase.FINISHING -> "● 正在处理视频…"
}

@Composable
private fun OverlayPill(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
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
            val hint = listOfNotNull(
                state.recognitionHint,
                if (state.instructionLoading) "正在查说明书…" else state.instructionError,
                if (state.instruction != null) "点开说明书" else null,
            ).joinToString(" · ").takeIf { it.isNotEmpty() }
            hint?.let {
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
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (state.error != null) MaterialTheme.colorScheme.error else ElderlyColors.OnValidSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenInstruction),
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

/** 悬浮卡统一半透明白底：让下方实时相机画面隐约可见，读文字仍保持高对比。 */
private val FloatingCardColor = Color.White.copy(alpha = 0.88f)

/** 采集态引导框比例（相对全屏取景视口；必须与 app 层 FrameRoi.RoiSpec 保持一致）。 */
private const val GUIDE_LEFT = 0.25f
private const val GUIDE_RIGHT = 0.75f
private const val GUIDE_TOP = 0.25f
private const val GUIDE_BOTTOM = 0.72f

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

/** 取景框达标/需调整色调（在摄像头画面上比主题色更亮，保证可辨识）。 */
private val ToneGood = Color(0xFF8BEFAE)
private val ToneWarn = Color(0xFFFFC46B)
