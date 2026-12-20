package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 首次配对页（横屏）：左侧讲清楚要做什么，右侧只有「输入 6 位数字 + 一个按钮」。
 * 老人不需要注册登录，配对成功后直接进入首页。
 */
@Composable
fun PairingScreen(
    viewModel: PairingViewModel,
    deviceModel: String,
    onPaired: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 每次重新进入配对页（例如令牌被吊销）都从空白开始，避免旧的成功状态直接跳转。
    LaunchedEffect(Unit) {
        viewModel.reset()
    }

    LaunchedEffect(state.paired) {
        if (state.paired) onPaired()
    }

    ElderlyScreen {
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = ElderlySizes.ContentMaxWidth),
            horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing * 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                Text("安心药盒", style = MaterialTheme.typography.titleLarge)
                Text(
                    "请家人打开网页，进入「设备管理」点「添加设备」，把 6 位数字告诉您",
                    fontSize = ElderlySizes.BodyText,
                )
                Text(
                    "绑定后这台手机就能直接查药、录药，不用再登录",
                    fontSize = ElderlySizes.BodyText,
                    color = ElderlyColors.Unknown,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    label = { Text("6 位数字") },
                    textStyle = TextStyle(fontSize = ElderlySizes.TitleText, textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
                    singleLine = true,
                )

                state.error?.let {
                    Text(it, color = ElderlyColors.Error, fontSize = ElderlySizes.BodyText)
                }

                Button(
                    onClick = { viewModel.pair(deviceModel) },
                    enabled = state.code.length == 6 && !state.pairing,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) {
                    Text(if (state.pairing) "正在绑定…" else "开始使用", fontSize = ElderlySizes.BodyText)
                }

                // 家属联调用：换局域网 IP 时在这里改，不需要重新打包
                TextButton(onClick = viewModel::openServerSettings) {
                    Text("服务器设置", fontSize = ElderlySizes.BodyText, color = ElderlyColors.Unknown)
                }
                if (state.serverSaved) {
                    Text("地址已保存", fontSize = ElderlySizes.BodyText, color = ElderlyColors.Unknown)
                }
            }
        }
    }
}
