package com.meditag.presentation

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.model.DrugInstruction
import com.meditag.presentation.components.ElderlyDateFormRow
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthInstructionSections
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.instructionSections
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** 结果页右栏的按需面板：二级内容不一次性堆叠，遵循「按需展开」原则。 */
private enum class ResultTab(val label: String) { FRAMES("识别依据"), INSTRUCTION("药品说明") }

/**
 * 识别结果全屏页（视频/照片识别成功后自动打开）：
 * - 左栏：关键信息（药名/生产日期/有效期/追溯码），可直接点「修改信息」内联编辑，日期走大格选择器；
 * - 右栏：[ResultTab] 切换 关键帧依据 / AI 说明书要点，宽屏双栏各自滚动，窄屏自动单栏堆叠；
 * - 底部常驻「修改信息·完成修改 / 确认入库」，修改直接写回 EntryViewModel 表单状态。
 * 语音问答已移出本面板，由 APP 全局助手承接。
 */
@Composable
fun RecognitionResultPanel(
    state: EntryViewModel.UiState,
    onClose: () -> Unit,
    onConfirmSave: () -> Unit,
    onRetryInstruction: () -> Unit,
    onNameChange: (String) -> Unit = {},
    onProductionDateChange: (String) -> Unit = {},
    onExpiryDateChange: (String) -> Unit = {},
    onTraceCodeChange: (String) -> Unit = {},
) {
    val frames = state.recognitionPhotos
    val fields = remember(state.name, state.productionDate, state.expiryDate, state.aiCandidate, frames) {
        RecognitionResultText.fields(
            name = state.name,
            productionDate = state.productionDate,
            expiryDate = state.expiryDate,
            traceCode = state.aiCandidate?.traceCode ?: state.scannedCode,
            candidate = state.aiCandidate,
            frames = frames,
        )
    }
    val referencedFrames = remember(fields) { RecognitionResultText.referencedFrameIndexes(fields) }
    val isVideo = remember(frames) { RecognitionResultText.isVideoFrames(frames) }
    val instruction = state.instruction
    val hasSections = remember(instruction) { instruction?.let { instructionSections(it).isNotEmpty() } == true }

    var editing by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(ResultTab.FRAMES) }

    HealthOverlayPanel(
        title = if (editing) "核对并修改" else "识别结果",
        onClose = onClose,
        footer = {
            HealthPillButton(
                text = if (editing) "完成修改" else "修改信息",
                onClick = { editing = !editing },
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HealthPillButton(
                text = when {
                    state.saving -> "正在保存…"
                    state.name.isBlank() -> "请先补填药名"
                    else -> "确认入库"
                },
                onClick = onConfirmSave,
                enabled = !state.saving && state.name.isNotBlank(),
                icon = Icons.Filled.Check,
                modifier = Modifier.weight(1.1f),
            )
        },
        sideScrollable = false,
        sideContent = {
            ResultTabRow(selected = tab, onSelect = { tab = it })
            when (tab) {
                ResultTab.FRAMES -> Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    FramesCard(frames = frames, referencedFrames = referencedFrames, isVideo = isVideo)
                }

                ResultTab.INSTRUCTION -> Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    InstructionPane(
                        state = state,
                        instruction = instruction,
                        hasSections = hasSections,
                        onRetryInstruction = onRetryInstruction,
                    )
                }
            }
        },
    ) {
        // 编辑态隐藏标注横幅，把有限的矮横屏高度留给输入字段；浏览态才展示 AI 来源说明
        if (!editing) {
            HealthBanner(
                text = RecognitionResultText.annotationBanner(frames),
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                icon = Icons.Filled.CheckCircle,
            )
        }

        // 条码确定性字段与 AI 高置信结果冲突：不静默二选一，逐条提示老人人工核对。
        state.codeConflicts.forEach { conflict ->
            val fieldLabel = when (conflict.field) {
                com.meditag.domain.scan.CodeBackedField.EXPIRY_DATE -> "有效期"
                com.meditag.domain.scan.CodeBackedField.PRODUCTION_DATE -> "生产日期"
                com.meditag.domain.scan.CodeBackedField.TRACE_CODE -> "追溯码"
            }
            HealthBanner(
                text = "$fieldLabel 不一致：条码为 ${conflict.codeValue}，AI 识别为 ${conflict.aiValue ?: "空"}，请核对药盒后手动确认",
                containerColor = ElderlyColors.ExpiringSoft,
                contentColor = ElderlyColors.OnExpiringSoft,
                icon = Icons.Filled.Warning,
            )
        }

        KeyInfoCard(
            fields = fields,
            frames = frames,
            editing = editing,
            state = state,
            onNameChange = onNameChange,
            onProductionDateChange = onProductionDateChange,
            onExpiryDateChange = onExpiryDateChange,
            onTraceCodeChange = onTraceCodeChange,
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
}

/** 右栏 Tab 选择行：三个等宽大按钮，当前项用主色填充。 */
@Composable
private fun ResultTabRow(selected: ResultTab, onSelect: (ResultTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ResultTab.entries.forEach { tab ->
            val active = tab == selected
            Surface(
                onClick = { onSelect(tab) },
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = CircleShape,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tab.label,
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 识别依据帧卡片：横向滑动缩略图，被字段引用为证据的帧高亮。 */
@Composable
private fun FramesCard(
    frames: List<EntryViewModel.CapturedPhoto>,
    referencedFrames: Set<Int>,
    isVideo: Boolean,
) {
    if (frames.isEmpty()) return
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (isVideo) "视频关键帧（AI 识别依据）" else "识别照片（AI 识别依据）",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            frames.forEachIndexed { index, frame ->
                FrameThumb(
                    frame = frame,
                    index = index + 1,
                    highlighted = (index + 1) in referencedFrames,
                )
            }
        }
    }
}

/** 说明书 Tab 面板：加载/免责/低置信警告/分区内容/失败重试。 */
@Composable
private fun InstructionPane(
    state: EntryViewModel.UiState,
    instruction: DrugInstruction?,
    hasSections: Boolean,
    onRetryInstruction: () -> Unit,
) {
    if (state.instructionLoading) {
        HealthBanner(
            text = "正在查询药品相关信息…",
            containerColor = ElderlyColors.PrimarySoft,
            contentColor = ElderlyColors.OnPrimarySoft,
        )
    }
    if (instruction != null && hasSections) {
        HealthBanner(
            text = "以下药品信息由 AI 根据药名整理，非官方说明书；请以药盒内说明书和医嘱为准",
            containerColor = ElderlyColors.ExpiringSoft,
            contentColor = ElderlyColors.OnExpiringSoft,
            icon = Icons.Filled.Warning,
        )
        if (instruction.confidence < DrugInstruction.LOW_CONFIDENCE) {
            HealthBanner(
                text = "这次信息把握不大，请一定核对药盒说明书",
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        HealthInstructionSections(instruction = instruction, modifier = Modifier.fillMaxWidth())
    } else if (!state.instructionLoading) {
        HealthCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = state.instructionError
                    ?: "没有查到药品相关信息，可点「重新查询」或查看药盒说明书",
                fontSize = ElderlySizes.BodyText,
                lineHeight = 32.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HealthPillButton(
                text = "重新查询",
                onClick = onRetryInstruction,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * 关键信息卡：浏览态为「标签 + 粗体值 + AI 来源标注」；
 * 修改态切换为大字号表单（日期带大格选择器），直接写回页面状态。
 */
@Composable
private fun KeyInfoCard(
    fields: List<RecognitionResultText.AnnotatedField>,
    frames: List<EntryViewModel.CapturedPhoto>,
    editing: Boolean,
    state: EntryViewModel.UiState,
    onNameChange: (String) -> Unit,
    onProductionDateChange: (String) -> Unit,
    onExpiryDateChange: (String) -> Unit,
    onTraceCodeChange: (String) -> Unit,
) {
    val compact = LocalElderlyCompact.current
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
    ) {
        Text(
            text = if (editing) "修改药品信息" else "识别关键信息",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (editing) {
            HealthFormRow(
                label = "药品名称",
                value = state.name,
                onValueChange = onNameChange,
                placeholder = "例如 阿托伐他汀",
                dense = compact,
                fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
            )
            ElderlyDateFormRow(
                label = "生产日期",
                value = state.productionDate,
                onValueChange = onProductionDateChange,
                placeholder = "如 2025-03",
                dense = compact,
            )
            ElderlyDateFormRow(
                label = "有效期至",
                value = state.expiryDate,
                onValueChange = onExpiryDateChange,
                placeholder = "如 2027-03",
                dense = compact,
            )
            HealthFormRow(
                label = "追溯码",
                value = state.aiCandidate?.traceCode ?: state.scannedCode.orEmpty(),
                onValueChange = onTraceCodeChange,
                placeholder = "可选，包装上的条码/追溯码",
                dense = compact,
                fieldHeight = if (compact) 56.dp else ElderlySizes.FieldHeight,
            )
            return@HealthCard
        }
        fields.forEach { field ->
            val valueSize = when (field.key) {
                "name" -> 30.sp
                "expiryDate" -> 28.sp
                else -> 26.sp
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = buildAnnotatedString {
                        append(field.label)
                        append("：")
                        if (field.recognized) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(field.value.orEmpty())
                            }
                        } else {
                            append("未识别")
                        }
                    },
                    fontSize = valueSize,
                    lineHeight = 38.sp,
                    color = if (field.recognized) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                val note = RecognitionResultText.sourceNote(field, frames)
                if (note != null) {
                    Text(
                        text = note,
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.Medium,
                        color = ElderlyColors.OnPrimarySoft,
                    )
                } else if (!field.recognized) {
                    Text(
                        text = "请核对药盒实物，或点下方「修改信息」补填",
                        fontSize = ElderlySizes.BodyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 关键帧缩略图：被字段引用为证据的帧加主色描边与「识别依据」角标。 */
@Composable
private fun FrameThumb(
    frame: EntryViewModel.CapturedPhoto,
    index: Int,
    highlighted: Boolean,
) {
    val shape = RoundedCornerShape(ElderlySizes.ControlRadius)
    // 解码放后台线程，避免进入结果页时主线程连续解码 6 张 JPEG 造成掉帧
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = frame.bytes) {
        value = withContext(Dispatchers.Default) { decodeThumbnail(frame.bytes) }
    }
    Column(
        modifier = Modifier.width(176.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(
                    if (highlighted) {
                        Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "第 $index 帧",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = "第 $index 帧",
                    fontSize = ElderlySizes.BodyText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (highlighted) {
                Text(
                    text = "识别依据",
                    color = Color.White,
                    fontSize = ElderlySizes.BodyText,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = "第 $index 帧",
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = frame.label?.trim()?.takeIf { it.isNotEmpty() } ?: "识别照片",
            fontSize = ElderlySizes.BodyText,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        frame.capturedAtMs?.let { ms ->
            Text(
                text = String.format(Locale.US, "%.1f 秒", ms / 1000.0),
                fontSize = ElderlySizes.BodyText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 缩略图解码：按目标尺寸降采样，避免把 6 张 1280px 原图整张解进内存。 */
private fun decodeThumbnail(bytes: ByteArray, targetPx: Int = 320): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / sample > targetPx || bounds.outHeight / sample > targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }
}.getOrNull()
