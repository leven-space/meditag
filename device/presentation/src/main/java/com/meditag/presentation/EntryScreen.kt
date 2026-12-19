package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.EntryViewModel.Step
import com.meditag.presentation.theme.ElderlyColors2
import com.meditag.presentation.theme.ElderlySizes

/**
 * 多板录入页（适老化：单页单任务、24sp+ 字号、64dp+ 触点）。
 * 填一次药名/效期 → 选板数 → 逐板「贴+碰」写 UID（回读校验）→ 一次事务上报。
 * 扫码/拍照仅用于向云端要候选并预填，必须人工核对确认；入库后自动上报识别记录。
 */
@Composable
fun EntryScreen(
    viewModel: EntryViewModel,
    onBackToTap: () -> Unit,
    onScan: () -> Unit = {},
    onPhoto: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(ElderlySizes.Padding)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
    ) {
        when (state.step) {
            Step.DETAILS -> DetailsContent(state, viewModel, onScan, onPhoto)
            Step.PACK_TAGS -> TaggingContent(state, viewModel)
            Step.SAVING -> Text("正在保存，请稍候…", fontSize = ElderlySizes.TitleText)
            Step.DONE -> DoneContent(state, viewModel, onBackToTap)
        }

        state.error?.let {
            Text(it, color = ElderlyColors2.Error, fontSize = ElderlySizes.BodyText)
        }
    }
}

@Composable
private fun DetailsContent(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    onScan: () -> Unit,
    onPhoto: () -> Unit,
) {
    Text("录入药品", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)

    state.aiNotice?.let {
        Text(it, fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Bold)
    }
    if (state.recognizing) {
        Text("正在向云端识别，请稍候…", fontSize = ElderlySizes.BodyText)
    }

    // 扫码/拍照只是「让云端先填个草稿」，下面每一项都要老人自己核对
    Button(
        onClick = onScan,
        enabled = !state.recognizing,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
    ) { Text("扫码录入", fontSize = ElderlySizes.BodyText) }
    Button(
        onClick = onPhoto,
        enabled = !state.recognizing,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Unknown),
    ) { Text("拍照认药", fontSize = ElderlySizes.BodyText) }

    OutlinedTextField(
        value = state.name,
        onValueChange = viewModel::onNameChange,
        label = { Text("药品名称", fontSize = ElderlySizes.BodyText) },
        textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        singleLine = true,
    )
    OutlinedTextField(
        value = state.productionDate,
        onValueChange = viewModel::onProductionDateChange,
        label = { Text("生产日期（如 2025-03）", fontSize = ElderlySizes.BodyText) },
        textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        singleLine = true,
    )
    OutlinedTextField(
        value = state.expiryDate,
        onValueChange = viewModel::onExpiryDateChange,
        label = { Text("有效期至（如 2027-03）", fontSize = ElderlySizes.BodyText) },
        textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        singleLine = true,
    )
    OutlinedTextField(
        value = state.batchNo,
        onValueChange = viewModel::onBatchNoChange,
        label = { Text("批号（可不填）", fontSize = ElderlySizes.BodyText) },
        textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        singleLine = true,
    )
    OutlinedTextField(
        value = state.traceCode,
        onValueChange = viewModel::onTraceCodeChange,
        label = { Text("追溯码（扫码自动填）", fontSize = ElderlySizes.BodyText) },
        textStyle = TextStyle(fontSize = ElderlySizes.BodyText),
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.FieldHeight),
        singleLine = true,
    )

    Text("这盒药有几板？", fontSize = ElderlySizes.BodyText, fontWeight = FontWeight.Bold)
    PackCountRow(state.packCount, state.maxPacks) { viewModel.startTagging(it) }

    Button(
        onClick = viewModel::confirmAndSave,
        enabled = !state.saving,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
    ) { Text("先入库，稍后贴标签", fontSize = ElderlySizes.BodyText) }
}

@Composable
private fun PackCountRow(selected: Int, maxPacks: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing)) {
        (1..maxPacks).chunked(PACK_BUTTONS_PER_ROW).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
            ) {
                row.forEach { count ->
                    Button(
                        onClick = { onSelect(count) },
                        modifier = Modifier.weight(1f).height(ElderlySizes.ButtonHeight),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (count == selected) {
                                ElderlyColors2.Valid
                            } else {
                                ElderlyColors2.Unknown
                            },
                        ),
                    ) { Text("$count 板", fontSize = ElderlySizes.BodyText) }
                }
                repeat(PACK_BUTTONS_PER_ROW - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TaggingContent(state: EntryViewModel.UiState, viewModel: EntryViewModel) {
    val awaiting = state.awaitingPackIndex
    Text(
        if (awaiting != null) "第 $awaiting 板（共 ${state.packCount} 板）" else "标签都贴好了",
        fontSize = ElderlySizes.TitleText,
        fontWeight = FontWeight.Bold,
    )
    state.hint?.let { Text(it, fontSize = ElderlySizes.BodyText) }
    Text(
        "已贴 ${state.writtenCount()}/${state.packCount} 板",
        fontSize = ElderlySizes.BodyText,
        fontWeight = FontWeight.Bold,
    )

    (1..state.packCount).forEach { index ->
        val uid = state.uidOf(index)
        val label = if (uid == null) "第 $index 板：还没贴" else "第 $index 板：$uid"
        Text(
            label,
            fontSize = ElderlySizes.BodyText,
            color = if (uid == null) ElderlyColors2.Expiring else ElderlyColors2.Valid,
        )
    }

    if (awaiting != null) {
        Button(
            onClick = viewModel::skipCurrentPack,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
            colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Unknown),
        ) { Text("这块先不贴", fontSize = ElderlySizes.BodyText) }
    }
    Button(
        onClick = viewModel::confirmAndSave,
        enabled = !state.saving,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
    ) { Text("确认入库", fontSize = ElderlySizes.BodyText) }
    Button(
        onClick = viewModel::backToDetails,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Unknown),
    ) { Text("回去改药名", fontSize = ElderlySizes.BodyText) }
}

@Composable
private fun DoneContent(
    state: EntryViewModel.UiState,
    viewModel: EntryViewModel,
    onBackToTap: () -> Unit,
) {
    val saved = state.saved
    Text("已保存：${saved?.medicine?.name.orEmpty()}", fontSize = ElderlySizes.TitleText, fontWeight = FontWeight.Bold)
    Text(
        "共 ${saved?.packs?.size ?: 0} 板，已贴 ${saved?.tags?.size ?: 0} 张标签",
        fontSize = ElderlySizes.BodyText,
    )
    if (saved != null && saved.medicine.needsTag) {
        Text("还有板没贴标签，家人可在网页上看到「待补标签」", fontSize = ElderlySizes.BodyText)
    }
    // 识别记录上报：只是日志，失败不影响已经入库的药，给一个「重试上报」即可
    when (state.reportState) {
        EntryViewModel.ReportState.REPORTING -> Text("正在上传本次识别记录…", fontSize = ElderlySizes.BodyText)
        EntryViewModel.ReportState.REPORTED -> Text("本次识别记录已上传", fontSize = ElderlySizes.BodyText)
        EntryViewModel.ReportState.FAILED -> {
            Text(
                state.reportError ?: "识别记录没上传成功",
                color = ElderlyColors2.Expiring,
                fontSize = ElderlySizes.BodyText,
            )
            Button(
                onClick = viewModel::retryReport,
                modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Expiring),
            ) { Text("重试上报", fontSize = ElderlySizes.BodyText) }
        }
        EntryViewModel.ReportState.NONE -> Unit
    }
    Button(
        onClick = viewModel::reset,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
    ) { Text("继续录入下一个", fontSize = ElderlySizes.BodyText) }
    Button(
        onClick = onBackToTap,
        modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        colors = ButtonDefaults.buttonColors(containerColor = ElderlyColors2.Unknown),
    ) { Text("回去碰一碰", fontSize = ElderlySizes.BodyText) }
}

/** 每行 3 个大按钮，保证每个触点 ≥64dp 且文字 24sp 不被挤压。 */
private const val PACK_BUTTONS_PER_ROW: Int = 3
