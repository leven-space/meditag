package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthDivider
import com.meditag.presentation.components.HealthFormRow
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthIconBadge
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthSegmentedProgress
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.theme.ElderlyColors

/**
 * 录入页（iPhone 健康「详情 + 编辑表单」结构）：
 * 左栏只做 AI 识别流水线（单入口 → 六面采集进度 → 一次上传分析），
 * 右栏是分组表单卡（三行 64dp 输入槽）+ 64dp 确认入库；保存后右栏切到写标签卡片。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBack: () -> Unit,
    onTakePhoto: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ElderlyScreen {
        HealthTopBar(title = "录入药品", onBack = onBack)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1.04f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AiCaptureCard(
                    state = state,
                    onTakePhoto = onTakePhoto,
                    onStartCapture = {
                        viewModel.startCapture()
                        onTakePhoto()
                    },
                    onRecognize = viewModel::recognizeCaptured,
                    onClear = viewModel::clearCapturedImages,
                    onCancel = viewModel::cancelCapture,
                )
                state.error?.let {
                    HealthBanner(
                        text = it,
                        containerColor = ElderlyColors.ExpiredSoft,
                        contentColor = ElderlyColors.OnExpiredSoft,
                        icon = Icons.Filled.Warning,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(0.96f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val saved = state.savedMedicine
                if (saved == null) {
                    MedicineFormCard(state = state, viewModel = viewModel)
                } else {
                    SavedMedicineCard(state = state, viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun AiCaptureCard(
    state: EntryViewModel.UiState,
    onTakePhoto: () -> Unit,
    onStartCapture: () -> Unit,
    onRecognize: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HealthIconBadge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                glyph = HealthGlyph.Camera,
                badgeSize = 56.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI 识别",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "拍药盒 6 个面，自动填好信息",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.captureMode) {
                Text(
                    text = "${state.capturedImages.size} / ${EntryViewModel.MAX_CAPTURE_IMAGES}",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        when {
            state.recognizing -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 5.dp,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "正在分析照片，请稍候…",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            state.captureMode -> {
                HealthSegmentedProgress(
                    filled = state.capturedImages.size,
                    total = EntryViewModel.MAX_CAPTURE_IMAGES,
                    color = MaterialTheme.colorScheme.primary,
                )
                state.captureHint?.let {
                    Text(
                        text = it,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.capturedImages.size < EntryViewModel.MAX_CAPTURE_IMAGES) {
                        HealthPillButton(
                            text = "拍第 ${state.capturedImages.size + 1} 面",
                            onClick = onTakePhoto,
                            modifier = Modifier.weight(1.25f),
                        )
                    }
                    if (state.capturedImages.isNotEmpty()) {
                        HealthPillButton(
                            text = "开始识别",
                            onClick = onRecognize,
                            modifier = Modifier.weight(1f),
                            containerColor = ElderlyColors.Rose,
                            contentColor = Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HealthPillButton(
                        text = "清空重拍",
                        onClick = onClear,
                        enabled = state.capturedImages.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    HealthPillButton(
                        text = "取消",
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            else -> HealthPillButton(
                text = "开始拍照（6 面）",
                onClick = onStartCapture,
                enabled = !state.saving,
                glyph = HealthGlyph.Camera,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        state.recognitionHint?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
    }
}

@Composable
private fun MedicineFormCard(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        HealthFormRow(
            label = "药品名称",
            value = state.name,
            onValueChange = viewModel::onNameChange,
            placeholder = "例如 阿托伐他汀",
        )
        HealthDivider()
        HealthFormRow(
            label = "生产日期",
            value = state.productionDate,
            onValueChange = viewModel::onProductionDateChange,
            placeholder = "如 2025-03",
        )
        HealthDivider()
        HealthFormRow(
            label = "有效期至",
            value = state.expiryDate,
            onValueChange = viewModel::onExpiryDateChange,
            placeholder = "如 2027-03",
        )
        Spacer(Modifier.height(12.dp))
        HealthPillButton(
            text = if (state.saving) "正在保存…" else "确认入库",
            onClick = viewModel::confirmAndSave,
            enabled = !state.saving,
            icon = Icons.Filled.Check,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SavedMedicineCard(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    val saved = state.savedMedicine ?: return
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HealthIconBadge(
                containerColor = ElderlyColors.Valid,
                contentColor = Color.White,
                icon = Icons.Filled.CheckCircle,
                badgeSize = 52.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "已保存",
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = saved.name,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            text = "下一步：把 NFC 贴纸贴到药盒上，点下面按钮后靠近手机写入",
            fontSize = 24.sp,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            state.awaitingTagWrite -> HealthBanner(
                text = "请把标签靠近手机背面…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )

            state.bindingTag -> HealthBanner(
                text = "正在绑定标签…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
                glyph = HealthGlyph.Contactless,
            )

            else -> HealthPillButton(
                text = "写入标签",
                onClick = viewModel::startTagWrite,
                enabled = state.savedPackId != null,
                glyph = HealthGlyph.Tag,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.tagWriteMessage?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ValidSoft,
                contentColor = ElderlyColors.OnValidSoft,
                icon = Icons.Filled.CheckCircle,
            )
        }
        state.tagWriteError?.let {
            HealthBanner(
                text = it,
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        HealthPillButton(
            text = "继续录入下一个",
            onClick = viewModel::clearSaved,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
