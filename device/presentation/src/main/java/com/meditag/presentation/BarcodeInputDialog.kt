package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthPillButton

/**
 * 条码/追溯码输入弹窗：老人或家属把药盒包装上的条码数字输入/粘贴后交给 AI 归纳候选字段。
 * 输入为空时禁用确认按钮，避免发起无意义的识别请求。
 */
@Composable
fun BarcodeInputDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "条码 / 追溯码识别",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HealthFormRow(
                    label = "包装码",
                    value = code,
                    onValueChange = { code = it },
                    placeholder = "输入或粘贴条码数字",
                )
                Text(
                    text = "在药盒背面或侧面找到条形码、二维码或 20 位追溯码，输入后由 AI 帮您识别药名和有效期。",
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            HealthPillButton(
                text = "开始识别",
                onClick = { onConfirm(code) },
                enabled = code.isNotBlank(),
            )
        },
        dismissButton = {
            HealthPillButton(
                text = "取消",
                onClick = onDismiss,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}
