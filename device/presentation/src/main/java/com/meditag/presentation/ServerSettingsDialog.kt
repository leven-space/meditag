package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/** 后台地址设置弹窗：配对页与首页共用，换 IP 时随时可改。 */
@Composable
fun ServerSettingsDialog(viewModel: PairingViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.editingServer) {
        return
    }

    AlertDialog(
        onDismissRequest = viewModel::dismissServerSettings,
        title = { Text("后台服务器地址") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing)) {
                OutlinedTextField(
                    value = state.serverUrlDraft,
                    onValueChange = viewModel::onServerUrlChange,
                    label = { Text("地址") },
                    placeholder = { Text("http://192.168.1.10:8080") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "只填 http(s)://IP:端口，不要带路径",
                    fontSize = ElderlySizes.BodyText,
                    color = ElderlyColors.Unknown,
                )
                state.serverError?.let {
                    Text(it, fontSize = ElderlySizes.BodyText, color = ElderlyColors.Error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::saveServerUrl) {
                Text("保存", fontSize = ElderlySizes.BodyText)
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissServerSettings) {
                Text("取消", fontSize = ElderlySizes.BodyText)
            }
        },
    )
}
