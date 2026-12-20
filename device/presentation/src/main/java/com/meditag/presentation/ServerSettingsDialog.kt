package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthPillButton

/** 后台地址设置弹窗：Health 风格 28dp 圆角白卡 + 分组输入槽 + 胶囊按钮。 */
@Composable
fun ServerSettingsDialog(viewModel: PairingViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.editingServer) {
        return
    }

    AlertDialog(
        onDismissRequest = viewModel::dismissServerSettings,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "后台服务器地址",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HealthFormRow(
                    label = "地址",
                    value = state.serverUrlDraft,
                    onValueChange = viewModel::onServerUrlChange,
                    placeholder = "http://192.168.1.10:8080",
                )
                Text(
                    text = "只填 http(s)://IP:端口，不要带路径",
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.serverError?.let {
                    Text(
                        text = it,
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            HealthPillButton(
                text = "保存",
                onClick = viewModel::saveServerUrl,
            )
        },
        dismissButton = {
            HealthPillButton(
                text = "取消",
                onClick = viewModel::dismissServerSettings,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}
