package com.meditag.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.presentation.RecognitionViewModel.TapState
import com.meditag.presentation.theme.ElderlyColors2
import com.meditag.presentation.theme.ElderlySizes

/**
 * 待碰页 / 播报页（认药流主界面）：默认只提示「把药贴上来」，取消首页选择题。
 * 一碰两自动分流：已建档 → 大字播报；未建档 → 一键转建档；失败 → 大字重试。
 */
@Composable
fun TapScreen(
    viewModel: RecognitionViewModel,
    onStartEntry: (uid: String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TapContent(
        state = state,
        onRetry = viewModel::retry,
        onRetryReport = viewModel::retryReport,
        onReset = viewModel::resetToIdle,
        onStartEntry = onStartEntry,
    )
}

@Composable
private fun TapContent(
    state: TapState,
    onRetry: () -> Unit,
    onRetryReport: () -> Unit,
    onReset: () -> Unit,
    onStartEntry: (uid: String?) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(ElderlySizes.Padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing, Alignment.CenterVertically),
    ) {
        when (state) {
            is TapState.Idle -> IdleContent(onStartEntry)

            is TapState.Resolving -> Text("正在识别，请稍候…", fontSize = ElderlySizes.TitleText)

            is TapState.Found -> FoundContent(state, onRetry, onRetryReport)

            is TapState.NeedRegister -> {
                Text("这个标签还没建档", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)
                Text(state.reason, fontSize = ElderlySizes.BodyText)
                Button(
                    onClick = { onStartEntry(state.uid) },
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("现在就建档", fontSize = ElderlySizes.BodyText) }
                SecondaryButton("换成别的药", onReset)
            }

            is TapState.Failed -> {
                Text(state.message, color = ElderlyColors2.Error, fontSize = ElderlySizes.TitleText)
                Text("检查网络后，把药再贴一下手机", fontSize = ElderlySizes.BodyText)
                Button(
                    onClick = onRetry,
                    enabled = state.uid != null,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("再试一次", fontSize = ElderlySizes.BodyText) }
                SecondaryButton("重新贴药", onReset)
            }
        }
    }
}

@Composable
private fun IdleContent(onStartEntry: (uid: String?) -> Unit) {
    Text("把药贴到手机背面", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)
    Text("听到提示音就不用操作，会自动告诉您是什么药", fontSize = ElderlySizes.BodyText)
    SecondaryButton("药品还没建档？点这里录入", onClick = { onStartEntry(null) })
}

@Composable
private fun FoundContent(state: TapState.Found, onRetry: () -> Unit, onRetryReport: () -> Unit) {
    val result = state.result
    Text("这是：${result.medicine.name}", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)
    Text("有效期至：${result.medicine.expiryDate ?: "不清楚"}", fontSize = ElderlySizes.BodyText)
    Text(
        "第 ${result.packIndex} 板（共 ${result.packCount} 板）",
        fontSize = ElderlySizes.BodyText,
        fontWeight = FontWeight.Bold,
    )
    StatusBlock(result.status)
    Text("再碰一下，或者按下面的按钮重复听", fontSize = ElderlySizes.BodyText)
    // 识别记录上报失败只是副行提示，不影响已经播报的药名与效期
    if (state.reportState == RecognitionViewModel.ReportState.FAILED) {
        Text(
            "这次记录没上传成功，可点下面按钮重试",
            color = ElderlyColors2.Expiring,
            fontSize = ElderlySizes.BodyText,
        )
        Button(
            onClick = onRetryReport,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
            colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Expiring),
        ) { Text("重试上传记录", fontSize = ElderlySizes.BodyText) }
    }
    Button(
        onClick = onRetry,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
    ) { Text("再听一遍", fontSize = ElderlySizes.BodyText) }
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

@Composable
private fun SecondaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Unknown),
    ) { Text(label, fontSize = ElderlySizes.BodyText) }
}
