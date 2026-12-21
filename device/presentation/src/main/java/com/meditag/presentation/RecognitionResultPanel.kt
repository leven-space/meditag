package com.meditag.presentation

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes
import java.util.Locale

/**
 * 识别结果全屏页（视频/照片识别成功后自动打开，与药品说明书同一套应用内遮罩模式）：
 * - 关键信息（药名/生产日期/有效期/追溯码）像电子合同一样**加粗**展示；
 * - 每个字段下方用 AI 证据帧标注来源（如「AI 标注：来自第 1 帧 · 正面停留 · 6.2 秒」）；
 * - 横向展示视频关键帧缩略图，被字段引用为证据的帧高亮「识别依据」；
 * - 同页展示 AI 整理的药品相关信息（说明书要点），顶部常驻免责条；
 * - 「药品问答助手」支持语音提问（DashScope 流式 ASR，实时显示转写）+ 大模型流式回答 + 流式语音播报，并提供常见问题快捷按钮；
 * - 进入页面自动语音播报摘要，底部提供「再听一遍 / 返回修改 / 确认入库」。
 */
@Composable
fun RecognitionResultPanel(
    state: EntryViewModel.UiState,
    onClose: () -> Unit,
    onReplay: () -> Unit,
    onConfirmSave: () -> Unit,
    onRetryInstruction: () -> Unit,
    onToggleListening: () -> Unit,
    onAskQuestion: (String) -> Unit,
) {
    BackHandler(onBack = onClose)
    val scrollState = rememberScrollState()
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
    val sections = remember(instruction) { instruction?.let(::instructionSections).orEmpty() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(ElderlySizes.CardRadius),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "识别结果",
                        fontSize = ElderlySizes.CardTitleText,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "关闭",
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = onClose)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.widthIn(max = ElderlySizes.ContentMaxWidth)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HealthBanner(
                                text = RecognitionResultText.annotationBanner(frames),
                                containerColor = ElderlyColors.PrimarySoft,
                                contentColor = ElderlyColors.OnPrimarySoft,
                                icon = Icons.Filled.CheckCircle,
                            )

                            KeyInfoCard(fields = fields, frames = frames)

                            QaAssistantCard(
                                state = state,
                                onToggleListening = onToggleListening,
                                onAskQuestion = onAskQuestion,
                            )

                            if (frames.isNotEmpty()) {
                                HealthCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 16.dp,
                                        vertical = 12.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (isVideo) "视频关键帧（AI 识别依据）" else "识别照片（AI 识别依据）",
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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

                            if (state.instructionLoading) {
                                HealthBanner(
                                    text = "正在查询药品相关信息…",
                                    containerColor = ElderlyColors.PrimarySoft,
                                    contentColor = ElderlyColors.OnPrimarySoft,
                                )
                            }

                            if (instruction != null && sections.isNotEmpty()) {
                                HealthBanner(
                                    text = "以下药品信息由 AI 根据药名整理，非官方说明书；请以药盒内说明书和医嘱为准",
                                    containerColor = ElderlyColors.ExpiringSoft,
                                    contentColor = ElderlyColors.OnExpiringSoft,
                                    icon = Icons.Filled.Warning,
                                )
                                if (instruction.confidence < LOW_CONFIDENCE) {
                                    HealthBanner(
                                        text = "这次信息把握不大，请一定核对药盒说明书",
                                        containerColor = ElderlyColors.ExpiredSoft,
                                        contentColor = ElderlyColors.OnExpiredSoft,
                                        icon = Icons.Filled.Warning,
                                    )
                                }
                                sections.forEach { (label, value) ->
                                    HealthCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = 16.dp,
                                            vertical = 10.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = ElderlySizes.BodyText,
                                            fontWeight = FontWeight.Bold,
                                            color = ElderlyColors.OnPrimarySoft,
                                        )
                                        Text(
                                            text = value,
                                            fontSize = ElderlySizes.BodyText,
                                            lineHeight = 32.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            } else if (!state.instructionLoading) {
                                HealthCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 16.dp,
                                        vertical = 10.dp,
                                    ),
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
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HealthPillButton(
                        text = "再听一遍",
                        onClick = onReplay,
                        glyph = HealthGlyph.Speaker,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = "返回修改",
                        onClick = onClose,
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
                }
            }
        }
    }
}

/** 关键信息卡：标签正常字重 + 值粗体（电子合同式强调），下方 AI 标注证据帧来源。 */
@Composable
private fun KeyInfoCard(
    fields: List<RecognitionResultText.AnnotatedField>,
    frames: List<EntryViewModel.CapturedPhoto>,
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "识别关键信息",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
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
                        text = "请核对药盒实物",
                        fontSize = ElderlySizes.BodyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 结果页药品问答助手：语音提问（ASR）+ 大模型回答 + 语音播报，配常见问题快捷按钮。 */
@Composable
private fun QaAssistantCard(
    state: EntryViewModel.UiState,
    onToggleListening: () -> Unit,
    onAskQuestion: (String) -> Unit,
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HealthIconBadge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                glyph = HealthGlyph.Mic,
                badgeSize = 48.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "药品问答助手",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        state.qaListening -> "正在听您说话，请直接说出问题…"
                        state.qaThinking -> "正在想，请稍等…"
                        state.qaSpeaking -> "正在播报回答，可点下面按钮继续问"
                        else -> "可以问我这个药怎么吃、有什么禁忌、过期了吗"
                    },
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = 30.sp,
                    fontWeight = if (state.qaListening || state.qaThinking || state.qaSpeaking) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Normal
                    },
                    color = if (state.qaListening || state.qaThinking || state.qaSpeaking) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (state.qaThinking) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        if (state.qaListening && state.qaPartial.isNotBlank()) {
            Text(
                text = "您说：${state.qaPartial}",
                fontSize = ElderlySizes.BodyText,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
                color = ElderlyColors.OnPrimarySoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
                    .background(ElderlyColors.PrimarySoft)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (state.qaMessages.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.qaMessages.forEach { message -> QaBubble(message) }
            }
        }

        state.qaError?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QUICK_QUESTIONS.forEach { question ->
                HealthPillButton(
                    text = question.label,
                    onClick = { onAskQuestion(question.prompt) },
                    enabled = !state.qaThinking && !state.qaListening,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        HealthPillButton(
            text = when {
                state.qaListening -> "正在听，点一下取消"
                state.qaThinking -> "正在想，请稍等…"
                state.qaSpeaking -> "正在播报，点一下继续问"
                else -> "点一下，说出您的问题"
            },
            onClick = onToggleListening,
            enabled = !state.qaThinking,
            glyph = HealthGlyph.Mic,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun QaBubble(message: EntryViewModel.QaMessage) {
    val container = if (message.fromUser) {
        ElderlyColors.PrimarySoft
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (message.fromUser) {
        ElderlyColors.OnPrimarySoft
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
                .background(container)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (message.fromUser) "您问" else "助手回答",
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            Text(
                text = message.text,
                fontSize = ElderlySizes.BodyText,
                lineHeight = 32.sp,
                color = contentColor,
            )
        }
    }
}

/** 快捷问题：老人不方便说长句时一点即问（仍走同一大模型 + TTS 链路）。 */
private data class QuickQuestion(val label: String, val prompt: String)

private val QUICK_QUESTIONS = listOf(
    QuickQuestion("怎么服用", "这个药怎么服用？"),
    QuickQuestion("有什么禁忌", "这个药有什么禁忌？"),
    QuickQuestion("要注意什么", "吃这个药要注意什么？"),
)

/** 关键帧缩略图：被字段引用为证据的帧加主色描边与「识别依据」角标。 */
@Composable
private fun FrameThumb(
    frame: EntryViewModel.CapturedPhoto,
    index: Int,
    highlighted: Boolean,
) {
    val shape = RoundedCornerShape(ElderlySizes.ControlRadius)
    val bitmap = remember(frame.bytes) { decodeThumbnail(frame.bytes) }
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
                    bitmap = bitmap,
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

private const val LOW_CONFIDENCE = 0.5f
