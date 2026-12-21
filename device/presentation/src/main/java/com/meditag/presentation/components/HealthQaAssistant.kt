package com.meditag.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.presentation.QaMessage
import com.meditag.presentation.QaUiState
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/** 常见问题快捷入口：老人不方便说长句时一点即问（仍走同一大模型 + TTS 链路）。 */
private data class QuickQuestion(val label: String, val prompt: String)

private val QUICK_QUESTIONS = listOf(
    QuickQuestion("怎么服用", "这个药怎么服用？"),
    QuickQuestion("有什么禁忌", "这个药有什么禁忌？"),
    QuickQuestion("要注意什么", "吃这个药要注意什么？"),
)

/**
 * 药品问答助手卡片（识别结果页与碰一碰识别页共用）：
 * 语音提问（流式 ASR 转写预览）+ 大模型流式回答 + 流式语音播报 + 常见问题快捷按钮。
 */
@Composable
fun HealthQaAssistantCard(
    qa: QaUiState,
    onToggleListening: () -> Unit,
    onAskQuestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = qa.listening || qa.thinking || qa.speaking
    HealthCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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
                        qa.listening -> "正在听您说话，请直接说出问题…"
                        qa.thinking -> "正在想，请稍等…"
                        qa.speaking -> "正在播报回答，可点下面按钮继续问"
                        else -> "可以问我这个药怎么吃、有什么禁忌、过期了吗"
                    },
                    fontSize = ElderlySizes.BodyText,
                    lineHeight = 30.sp,
                    fontWeight = if (busy) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (qa.thinking) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        if (qa.listening && qa.partial.isNotBlank()) {
            Text(
                text = "您说：${qa.partial}",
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

        if (qa.messages.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                qa.messages.forEach { message -> QaBubble(message) }
            }
        }

        qa.error?.let {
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
                    enabled = !qa.thinking && !qa.listening,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        HealthPillButton(
            text = when {
                qa.listening -> "正在听，点一下取消"
                qa.thinking -> "正在想，请稍等…"
                qa.speaking -> "正在播报，点一下继续问"
                else -> "点一下，说出您的问题"
            },
            onClick = onToggleListening,
            enabled = !qa.thinking,
            glyph = HealthGlyph.Mic,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun QaBubble(message: QaMessage) {
    val container = if (message.fromUser) ElderlyColors.PrimarySoft else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (message.fromUser) ElderlyColors.OnPrimarySoft else MaterialTheme.colorScheme.onSurface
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
