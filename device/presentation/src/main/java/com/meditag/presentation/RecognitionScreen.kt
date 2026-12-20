package com.meditag.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 识别页（横屏左右分栏）：左栏只看结果（药名 + 效期 + 状态色块），右栏只放操作按钮，
 * 手指落点集中在右侧，适合手机固定在翻盖上时使用。
 * 碰一碰后零点击自动语音播报；「再听一遍」重播刚才那段语音，不是重新查一次云端。
 */
@Composable
fun RecognitionScreen(
    viewModel: RecognitionViewModel,
    currentTagUid: () -> String?,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ElderlyScreen {
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = ElderlySizes.ContentMaxWidth),
            horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing * 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                when {
                    state.loading -> Text("正在读取药品信息…", fontSize = ElderlySizes.BodyText)

                    state.error != null -> Text(
                        state.error!!,
                        color = ElderlyColors.Error,
                        fontSize = ElderlySizes.BodyText,
                    )

                    state.medicineName != null -> {
                        Text(
                            "这是：${state.medicineName}",
                            fontSize = ElderlySizes.TitleText,
                            fontWeight = FontWeight.Bold,
                        )
                        Text("有效期至：${state.expiryDate ?: "不清楚"}", fontSize = ElderlySizes.BodyText)
                        StatusBlock(state.status)
                        if (state.announcing) {
                            Text(
                                "正在为您朗读…",
                                color = ElderlyColors.Unknown,
                                fontSize = ElderlySizes.BodyText,
                            )
                        }
                        state.speechError?.let {
                            Text(it, color = ElderlyColors.Unknown, fontSize = ElderlySizes.BodyText)
                        }
                    }

                    else -> {
                        Text("请把贴有标签的药品靠近手机", fontSize = ElderlySizes.TitleText)
                        Text("碰一下就会自动念出药名、有效期和能不能吃", fontSize = ElderlySizes.BodyText)
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                when {
                    state.error != null -> Button(
                        onClick = { currentTagUid()?.let(viewModel::retry) },
                        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    ) { Text("重新读取", fontSize = ElderlySizes.BodyText) }

                    state.medicineName != null -> Button(
                        onClick = viewModel::replaySpeech,
                        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    ) { Text("再听一遍", fontSize = ElderlySizes.BodyText) }
                }

                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("返回首页", fontSize = ElderlySizes.BodyText) }
            }
        }
    }
}

@Composable
private fun StatusBlock(status: ExpiryStatus) {
    val (label, color) = when (status) {
        ExpiryStatus.VALID -> "可以放心使用" to ElderlyColors.Valid
        ExpiryStatus.EXPIRING -> "快到期，请优先使用" to ElderlyColors.Expiring
        ExpiryStatus.EXPIRED -> "已过期，请勿服用" to ElderlyColors.Expired
        ExpiryStatus.UNKNOWN -> "日期不清楚，请家人核对" to ElderlyColors.Unknown
    }
    Text(
        text = label,
        color = Color.White,
        fontSize = ElderlySizes.TitleText,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .background(color)
            .padding(ElderlySizes.Spacing),
    )
}
