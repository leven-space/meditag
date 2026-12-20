package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 录入页（横屏两栏）：左栏只管填字段，右栏只管「确认入库 + 写标签」。
 * 保存后展开的写标签区块留在右栏，不会把主按钮顶出屏幕。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBack: () -> Unit,
    onTakePhoto: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ElderlyScreen {
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = ElderlySizes.ContentMaxWidth),
            horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing * 2),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                Text("录入药品", style = MaterialTheme.typography.titleLarge)

                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                    ),
                ) { Text("返回主页", fontSize = ElderlySizes.BodyText) }

                if (!state.captureMode) {
                    // 单个 AI 识别入口：点一次进入六面拍摄，逐面拍完后一次上传分析
                    Button(
                        onClick = {
                            viewModel.startCapture()
                            onTakePhoto()
                        },
                        enabled = !state.recognizing && !state.saving,
                        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    ) { Text("AI 识别（拍药盒 6 面）", fontSize = ElderlySizes.BodyText) }
                } else {
                    // 六面采集面板：已拍 N / 6 面 + 逐面拍摄 + 开始识别
                    state.captureHint?.let {
                        Text(it, color = ElderlyColors.Valid, fontSize = ElderlySizes.BodyText)
                    }
                    if (state.capturedImages.size < EntryViewModel.MAX_CAPTURE_IMAGES) {
                        Button(
                            onClick = onTakePhoto,
                            enabled = !state.recognizing,
                            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                        ) {
                            Text(
                                "拍第 ${state.capturedImages.size + 1} 面",
                                fontSize = ElderlySizes.BodyText,
                            )
                        }
                    }
                    Button(
                        onClick = viewModel::recognizeCaptured,
                        enabled = state.capturedImages.isNotEmpty() && !state.recognizing,
                        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    ) { Text("开始识别", fontSize = ElderlySizes.BodyText) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
                    ) {
                        Button(
                            onClick = viewModel::clearCapturedImages,
                            enabled = state.capturedImages.isNotEmpty() && !state.recognizing,
                            modifier = Modifier.weight(1f).height(ElderlySizes.ButtonHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) { Text("清空重拍", fontSize = ElderlySizes.BodyText) }
                        Button(
                            onClick = viewModel::cancelCapture,
                            enabled = !state.recognizing,
                            modifier = Modifier.weight(1f).height(ElderlySizes.ButtonHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) { Text("取消", fontSize = ElderlySizes.BodyText) }
                    }
                }
                if (state.recognizing) {
                    Text("正在分析照片，请稍候…", color = ElderlyColors.Valid, fontSize = ElderlySizes.TitleText)
                }
                state.recognitionHint?.let {
                    Text(it, color = ElderlyColors.Valid, fontSize = ElderlySizes.BodyText)
                }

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

                state.error?.let { Text(it, color = ElderlyColors.Error, fontSize = ElderlySizes.BodyText) }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                if (state.savedMedicine == null) {
                    Text("填好药名和有效期后，点下面按钮确认入库", fontSize = ElderlySizes.BodyText)
                }

                Button(
                    onClick = viewModel::confirmAndSave,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                ) {
                    Text(if (state.saving) "正在保存…" else "确认入库", fontSize = ElderlySizes.BodyText)
                }

                state.savedMedicine?.let { med ->
                    Text("已保存：${med.name}", color = ElderlyColors.Valid, fontSize = ElderlySizes.BodyText)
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
                        Text(it, color = ElderlyColors.Valid, fontSize = ElderlySizes.BodyText)
                    }
                    state.tagWriteError?.let {
                        Text(it, color = ElderlyColors.Error, fontSize = ElderlySizes.BodyText)
                    }
                    Button(
                        onClick = viewModel::clearSaved,
                        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors.Unknown),
                    ) { Text("继续录入下一个", fontSize = ElderlySizes.BodyText) }
                }
            }
        }
    }
}
