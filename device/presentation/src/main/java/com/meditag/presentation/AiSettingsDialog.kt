package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.AiConnectionTest
import com.meditag.domain.model.AiModelInfo
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors
import java.util.Locale

/**
 * AI 直连设置弹窗（全宽两栏，横屏手机一屏可放下）：
 * - 顶栏：标题 + 测试连接 / 取消 / 保存（64dp 胶囊按钮）；
 * - 左栏：AI 密钥、接口地址、模型、高级参数（温度 / 最大输出）大输入框；
 * - 右栏：获取模型 + 状态提示（测试结果/校验错误/模型参数）+ 可点选模型列表（视觉模型优先）。
 * 密钥输入以密码圆点掩码显示，保存后只存本机加密存储，不经过后台。
 */
@Composable
fun AiSettingsDialog(viewModel: AiSettingsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.editing) return

    var focusedField by remember { mutableStateOf<SettingsField?>(null) }
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val availableHeight = maxHeight
        // 键盘弹出把可用高度压得很矮时：整弹窗纵向滚动，并自动滚到当前聚焦字段
        val denseHeight = availableHeight < ElderlySizesDialog.FixedLayoutMinHeight
        BackHandler {
            if (denseHeight) focusManager.clearFocus() else viewModel.dismiss()
        }
        LaunchedEffect(denseHeight, focusedField) {
            if (denseHeight) {
                val viewportPx = with(density) { availableHeight.toPx() }
                val centerPx = with(density) {
                    (ElderlySizesDialog.HeaderHeight + 6.dp + (focusedField?.scrollOffset() ?: 0.dp) + 28.dp).toPx()
                }
                scrollState.scrollTo((centerPx - viewportPx / 2f).toInt().coerceAtLeast(0))
            }
        }
        // 独立遮罩层（在弹窗主体之下）：吃掉空白区点击，防止穿透点到下层页面；
        // 不包裹主体，避免抢走输入框/按钮/列表的点击焦点。
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        )
        Surface(
            modifier = if (denseHeight) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            // 单一组合树：键盘弹出前后只改高度/滚动修饰，输入框焦点不丢失
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (denseHeight) {
                            Modifier.heightIn(max = availableHeight).verticalScroll(scrollState)
                        } else {
                            Modifier.fillMaxSize()
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                DialogHeader(state, viewModel)
                Spacer(Modifier.height(6.dp))
                DialogBody(
                    state = state,
                    viewModel = viewModel,
                    onFieldFocused = { focusedField = it },
                    modifier = if (denseHeight) {
                        Modifier.fillMaxWidth().height(ElderlySizesDialog.FixedBodyHeight)
                    } else {
                        Modifier.fillMaxWidth().weight(1f)
                    },
                )
            }
        }
    }
}

private enum class SettingsField(val rowIndex: Int) {
    API_KEY(0),
    BASE_URL(1),
    MODEL(2),
    TEMPERATURE(3),
    MAX_TOKENS(3),
    ;

    /** 聚焦字段在左栏中的纵向起点（用于键盘弹出时把该行滚到可视区中间）。 */
    fun scrollOffset(): Dp = (ElderlySizesDialog.RowHeight + 6.dp) * rowIndex
}

@Composable
private fun DialogBody(
    state: AiSettingsViewModel.UiState,
    viewModel: AiSettingsViewModel,
    onFieldFocused: (SettingsField) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ConfigColumn(
            state = state,
            viewModel = viewModel,
            onFieldFocused = onFieldFocused,
            modifier = Modifier.weight(ElderlySizesDialog.LEFT_COLUMN_WEIGHT).fillMaxHeight(),
        )
        ModelPanel(
            state = state,
            viewModel = viewModel,
            modifier = Modifier.weight(ElderlySizesDialog.RIGHT_COLUMN_WEIGHT).fillMaxHeight(),
        )
    }
}

@Composable
private fun DialogHeader(state: AiSettingsViewModel.UiState, viewModel: AiSettingsViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth().height(ElderlySizesDialog.HeaderHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "AI 识别设置",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        HealthPillButton(
            text = if (state.testing) "测试中…" else "测试连接",
            onClick = viewModel::testConnection,
            enabled = !state.testing,
            containerColor = ElderlyColors.PrimarySoft,
            contentColor = ElderlyColors.OnPrimarySoft,
        )
        HealthPillButton(
            text = "取消",
            onClick = viewModel::dismiss,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        HealthPillButton(
            text = "保存",
            onClick = viewModel::save,
        )
    }
}

@Composable
private fun ConfigColumn(
    state: AiSettingsViewModel.UiState,
    viewModel: AiSettingsViewModel,
    onFieldFocused: (SettingsField) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SettingField(
            label = "AI 密钥",
            value = state.apiKey,
            onValueChange = viewModel::onApiKeyChange,
            placeholder = "sk-...",
            masked = true,
            onFocus = { onFieldFocused(SettingsField.API_KEY) },
        )
        SettingField(
            label = "接口地址",
            value = state.baseUrl,
            onValueChange = viewModel::onBaseUrlChange,
            placeholder = "https://.../compatible-mode/v1",
            onFocus = { onFieldFocused(SettingsField.BASE_URL) },
        )
        SettingField(
            label = "模型",
            value = state.model,
            onValueChange = viewModel::onModelChange,
            placeholder = "qwen4-max",
            onFocus = { onFieldFocused(SettingsField.MODEL) },
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(ElderlySizesDialog.RowHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingField(
                label = "温度",
                value = state.temperature,
                onValueChange = viewModel::onTemperatureChange,
                placeholder = "0",
                labelWidth = ElderlySizesDialog.TempLabelWidth,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(0.9f),
                onFocus = { onFieldFocused(SettingsField.TEMPERATURE) },
            )
            SettingField(
                label = "最大输出",
                value = state.maxTokens,
                onValueChange = viewModel::onMaxTokensChange,
                placeholder = "32768",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1.25f),
                onFocus = { onFieldFocused(SettingsField.MAX_TOKENS) },
            )
        }
    }
}

@Composable
private fun SettingField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    labelWidth: Dp = ElderlySizesDialog.LabelWidth,
    masked: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onFocus: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.height(ElderlySizesDialog.RowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(labelWidth),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            keyboardOptions = keyboardOptions,
            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (onFocus != null) {
                        Modifier.onFocusChanged { if (it.isFocused) onFocus() }
                    } else {
                        Modifier
                    },
                ),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun ModelPanel(
    state: AiSettingsViewModel.UiState,
    viewModel: AiSettingsViewModel,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().height(ElderlySizesDialog.PanelHeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "模型与连通性",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            // 深度思考开关放在面板头部：一屏可见、不额外占高度，也不挤模型列表
            SmallPillButton(
                text = if (state.enableThinking) "思考：开" else "思考：关",
                onClick = { viewModel.onThinkingToggle(!state.enableThinking) },
            )
            SmallPillButton(
                text = if (state.loadingModels) "获取中…" else "获取模型",
                onClick = viewModel::fetchModels,
                enabled = !state.loadingModels,
            )
        }
        Spacer(Modifier.height(4.dp))
        StatusBanner(state)
        Spacer(Modifier.height(4.dp))

        if (state.models.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (state.loadingModels) "正在获取模型列表…" else "点「获取模型」拉取可用模型 ID",
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(state.models, key = { it.id }) { model ->
                    ModelRow(
                        model = model,
                        selected = model.id == state.model.trim(),
                        onClick = { viewModel.selectModel(model.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(state: AiSettingsViewModel.UiState) {
    val status = resolveStatus(state)
    val background = when (status.tone) {
        StatusTone.NEUTRAL -> ElderlyColors.PrimarySoft
        StatusTone.SUCCESS -> ElderlyColors.ValidSoft
        StatusTone.ERROR -> ElderlyColors.ExpiredSoft
    }
    val foreground = when (status.tone) {
        StatusTone.NEUTRAL -> ElderlyColors.OnPrimarySoft
        StatusTone.SUCCESS -> ElderlyColors.OnValidSoft
        StatusTone.ERROR -> ElderlyColors.OnExpiredSoft
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = status.text,
            fontSize = 24.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium,
            color = foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class StatusText(val text: String, val tone: StatusTone)

private enum class StatusTone { NEUTRAL, SUCCESS, ERROR }

private fun resolveStatus(state: AiSettingsViewModel.UiState): StatusText {
    state.error?.let { return StatusText(it, StatusTone.ERROR) }
    if (state.testing) return StatusText("正在测试连接…", StatusTone.NEUTRAL)
    state.testResult?.let { return testStatus(it) }
    state.modelsError?.let { return StatusText(it, StatusTone.ERROR) }
    state.selectedModelInfo?.let { return StatusText(modelSummary(it), StatusTone.NEUTRAL) }
    if (state.models.isNotEmpty()) {
        return StatusText("已获取 ${state.models.size} 个模型，点选即可填入模型 ID", StatusTone.NEUTRAL)
    }
    return StatusText("点「获取模型」拉取模型 ID；点「测试连接」验证密钥与模型", StatusTone.NEUTRAL)
}

private fun testStatus(result: AiConnectionTest): StatusText = if (result.success) {
    val latency = if (result.latencyMs > 0) " · ${result.latencyMs}ms" else ""
    val reply = result.reply?.takeIf { it.isNotBlank() }?.let { " · 回复「$it」" }.orEmpty()
    StatusText("连接成功$latency · ${result.model}$reply", StatusTone.SUCCESS)
} else {
    val latency = if (result.latencyMs > 0) "（${result.latencyMs}ms）" else ""
    StatusText("连接失败：${result.message}$latency", StatusTone.ERROR)
}

@Composable
private fun ModelRow(model: AiModelInfo, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(ElderlySizesDialog.ModelRowHeight),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ElderlyColors.PrimarySoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = model.id,
                fontSize = 24.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ElderlyColors.OnPrimarySoft else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (model.supportsVision) ModelTag("图像", ElderlyColors.OnPrimarySoft)
            if (model.supportsReasoning) ModelTag("推理", ElderlyColors.OnPrimarySoft)
            model.contextWindow?.let { window ->
                Text(
                    text = formatTokenCount(window),
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "当前模型",
                    tint = ElderlyColors.OnPrimarySoft,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelTag(text: String, contentColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 24.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun SmallPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(ElderlySizesDialog.SmallButtonHeight),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Text(text = text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun modelSummary(info: AiModelInfo): String = buildString {
    info.contextWindow?.let { append("上下文 ").append(formatTokenCount(it)).append(" · ") }
    info.maxOutputTokens?.let { append("最大输出 ").append(formatTokenCount(it)).append(" · ") }
    append(if (info.supportsVision) "支持图像" else "仅文本")
    if (info.supportsReasoning) append(" · 推理")
    append(" · ").append(info.id)
}

private fun formatTokenCount(value: Int): String = when {
    value >= 1_000_000 && value % 1_000_000 == 0 -> "${value / 1_000_000}M"
    value >= 1024 && value % 1024 == 0 -> "${value / 1024}K"
    value >= 1000 && value % 1000 == 0 -> "${value / 1000}K"
    else -> String.format(Locale.ROOT, "%d", value)
}

/** AI 设置弹窗内部尺寸常量（集中管理，便于按真机 904×407dp 横屏核算高度）。 */
private object ElderlySizesDialog {
    val HeaderHeight = 64.dp
    val RowHeight = 56.dp
    val LabelWidth = 100.dp
    val TempLabelWidth = 56.dp
    val PanelHeaderHeight = 52.dp
    val SmallButtonHeight = 52.dp
    val ModelRowHeight = 46.dp
    /** 可用高度低于该值（键盘弹出等）时弹窗改为整体纵向滚动。 */
    val FixedLayoutMinHeight = 300.dp
    /** 滚动模式下主体区固定高度（保证左右栏与模型列表可正常测量）。 */
    val FixedBodyHeight = 245.dp
    const val LEFT_COLUMN_WEIGHT = 0.96f
    const val RIGHT_COLUMN_WEIGHT = 1.04f
}
