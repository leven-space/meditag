package com.meditag.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.presentation.theme.ElderlyColors2
import com.meditag.presentation.theme.ElderlySizes

/** 识别页：碰一碰后零点击自动播报关键信息；大字 + 状态色块；失败可一键重试。 */
@Composable
fun RecognitionScreen(
    viewModel: RecognitionViewModel,
    currentTagUid: () -> String?,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.fillMaxSize().padding(ElderlySizes.Padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing, Alignment.CenterVertically),
    ) {
        when {
            state.loading -> Text("正在读取药品信息…", fontSize = ElderlySizes.BodyText)

            state.error != null -> {
                Text(state.error!!, color = ElderlyColors2.Error, fontSize = ElderlySizes.BodyText)
                Button(
                    onClick = { currentTagUid()?.let(viewModel::retry) },
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("重新读取", fontSize = ElderlySizes.BodyText) }
            }

            state.medicineName != null -> {
                Text("这是：${state.medicineName}", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)
                Text("有效期至：${state.expiryDate ?: "不清楚"}", fontSize = ElderlySizes.BodyText)
                StatusBlock(state.status)
                Button(
                    onClick = { currentTagUid()?.let(viewModel::retry) },
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("再听一遍", fontSize = ElderlySizes.BodyText) }
            }

            else -> {
                Text("请把贴有标签的药品靠近手机", fontSize = ElderlySizes.TitleText)
                Text("听到提示音后无需操作，会自动显示药品信息", fontSize = ElderlySizes.BodyText)
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        ) { Text("返回首页", fontSize = ElderlySizes.BodyText) }
    }
}

@Composable
private fun StatusBlock(status: ExpiryStatus) {
    val (label, color) = when (status) {
        ExpiryStatus.VALID -> "可以放心使用" to ElderlyColors2.Valid
        ExpiryStatus.EXPIRING -> "快到期，请优先使用" to ElderlyColors2.Expiring
        ExpiryStatus.EXPIRED -> "已过期，请勿服用" to ElderlyColors2.Expired
        ExpiryStatus.UNKNOWN -> "日期不清楚，请家人核对" to ElderlyColors2.Unknown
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
