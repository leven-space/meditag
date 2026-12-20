package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.theme.ElderlyColors2
import com.meditag.presentation.theme.ElderlySizes

/**
 * 录入页：单页单任务、大字段大按钮。AI/扫码候选仅预填，必须人工点「确认入库」。
 * 成功后再引导去贴 NFC 标签（写标签在识别/写入流程完成）。
 */
@Composable
fun EntryScreen(viewModel: EntryViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.fillMaxSize().padding(ElderlySizes.Padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
    ) {
        Text("录入药品", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = state.name,
            onValueChange = viewModel::onNameChange,
            label = { Text("药品名称") },
            textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
            singleLine = true,
        )
        OutlinedTextField(
            value = state.productionDate,
            onValueChange = viewModel::onProductionDateChange,
            label = { Text("生产日期（如 2025-03，可不清楚）") },
            textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
            singleLine = true,
        )
        OutlinedTextField(
            value = state.expiryDate,
            onValueChange = viewModel::onExpiryDateChange,
            label = { Text("有效期至（如 2027-03，可不清楚）") },
            textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
            singleLine = true,
        )

        state.error?.let { Text(it, color = ElderlyColors2.Error, fontSize = ElderlySizes.BodyText) }

        Button(
            onClick = viewModel::confirmAndSave,
            enabled = !state.saving,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        ) {
            Text(if (state.saving) "正在保存…" else "确认入库", fontSize = ElderlySizes.BodyText)
        }

        state.savedMedicine?.let { med ->
            Text("已保存：${med.name}", color = ElderlyColors2.Valid, fontSize = ElderlySizes.BodyText)
            Text("下一步：把 NFC 贴纸贴到药盒，点下面按钮后靠近手机写入", fontSize = ElderlySizes.BodyText)
            when {
                state.awaitingTagWrite -> Text("请把标签靠近手机背面…", fontSize = ElderlySizes.TitleText)
                state.bindingTag -> Text("正在绑定标签…", fontSize = ElderlySizes.BodyText)
                else -> Button(
                    onClick = viewModel::startTagWrite,
                    enabled = state.savedPackId != null,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) { Text("写入标签", fontSize = ElderlySizes.BodyText) }
            }
            state.tagWriteMessage?.let {
                Text(it, color = ElderlyColors2.Valid, fontSize = ElderlySizes.BodyText)
            }
            state.tagWriteError?.let {
                Text(it, color = ElderlyColors2.Error, fontSize = ElderlySizes.BodyText)
            }
            Button(
                onClick = viewModel::clearSaved,
                modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5F6368)),
            ) { Text("继续录入下一个", fontSize = ElderlySizes.BodyText) }
        }
    }
}
