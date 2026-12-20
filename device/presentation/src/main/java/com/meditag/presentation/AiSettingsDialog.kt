package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthPillButton

/**
 * AI 直连设置弹窗：填写密钥 / 接口地址 / 模型名。
 * 密钥输入框以密码圆点掩码显示，保存后只存本机加密存储，不经过后台。
 */
@Composable
fun AiSettingsDialog(viewModel: AiSettingsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.editing) {
        return
    }

    AlertDialog(
        onDismissRequest = viewModel::dismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "AI 识别设置",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HealthFormRow(
                    label = "AI 密钥",
                    value = state.apiKey,
                    onValueChange = viewModel::onApiKeyChange,
                    placeholder = "sk-...",
                    visualTransformation = PasswordVisualTransformation(),
                )
                HealthFormRow(
                    label = "接口地址",
                    value = state.baseUrl,
                    onValueChange = viewModel::onBaseUrlChange,
                    placeholder = "https://.../compatible-mode/v1",
                )
                HealthFormRow(
                    label = "模型名称",
                    value = state.model,
                    onValueChange = viewModel::onModelChange,
                    placeholder = "qwen-vl-max",
                )
                Text(
                    text = "支持兼容 OpenAI 接口的多模态模型。密钥只保存在本机，不会上传到任何后台。",
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.error?.let {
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
                onClick = viewModel::save,
            )
        },
        dismissButton = {
            HealthPillButton(
                text = "取消",
                onClick = viewModel::dismiss,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}
