package com.meditag.presentation.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 全局语音助手全屏覆盖面板：右侧大卡 + 半透明遮罩。
 * 打开即申请麦克风并开始连续聆听；主按钮随阶段切换为「打断/重试」，关闭即释放麦克风。
 * 面板挂在 MainActivity 根层级，页面切换/语音导航时不销毁。
 */
@Composable
fun AssistantOverlay(
    state: AssistantUiState,
    onStart: () -> Unit,
    onClose: () -> Unit,
    onPrimaryAction: () -> Unit,
    onMicPermissionDenied: () -> Unit,
) {
    val context = LocalContext.current
    // 横屏药箱多为 904×407dp 紧凑高度：压缩面板留白与气泡行距，把高度让给消息区。
    val compact = LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP
    val permissionGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onStart() else onMicPermissionDenied()
    }

    // 面板每次打开（组合进入）自动申请权限并开始第一轮聆听。
    LaunchedEffect(Unit) {
        if (permissionGranted) onStart() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    BackHandler(onBack = onClose)

    Box(modifier = Modifier.fillMaxSize()) {
        // 遮罩：点击关闭；无涟漪避免误导老人以为可点内容。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )

        // 右侧面板容器：吃掉系统栏 inset，固定占高，内部卡片确定充满高度。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.62f)
                    .widthIn(max = ElderlySizes.AssistantPanelMaxWidth),
                shape = RoundedCornerShape(ElderlySizes.CardRadius),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (compact) 12.dp else ElderlySizes.Padding),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                ) {
                    Header(state = state, onClose = onClose, compact = compact)

                    // reverseLayout 聊天布局：最新一条始终锚定消息区底部，
                    // 流式回答增高时向上生长，无需手动跟随滚动，也不会裁切最新文字。
                    if (state.messages.isEmpty() && state.partial.isBlank()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Top,
                        ) {
                            EmptyHint(compact = compact)
                        }
                    } else {
                        LazyColumn(
                            reverseLayout = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                        ) {
                            if (state.phase == AssistantPhase.LISTENING && state.partial.isNotBlank()) {
                                item { PartialBubble(state.partial, compact = compact) }
                            }
                            items(state.messages.asReversed()) { message ->
                                AssistantBubble(message, compact = compact)
                            }
                        }
                    }

                    // 错误/暂停文案统一由底部 StatusRow 呈现，不再额外插 Banner，
                    // 避免 904×407 紧凑高度下双重显示并挤占消息区高度。

                    StatusRow(state = state, compact = compact)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HealthPillButton(
                            text = primaryButtonText(state),
                            onClick = {
                                if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    onPrimaryAction()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            glyph = HealthGlyph.Mic,
                            modifier = Modifier.weight(1.5f),
                        )
                        HealthPillButton(
                            text = "关闭",
                            onClick = onClose,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(state: AssistantUiState, onClose: () -> Unit, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (compact) {
            // 紧凑横屏：标题与页面上下文合并为一行，把纵向空间让给消息区。
            Text(
                text = "语音助手",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (state.contextLabel.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(ElderlySizes.ControlRadius),
                    color = ElderlyColors.PrimarySoft,
                    contentColor = ElderlyColors.OnPrimarySoft,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = state.contextLabel,
                        fontSize = 22.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        } else {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "语音助手",
                    fontSize = ElderlySizes.CardTitleText,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.contextLabel.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(ElderlySizes.ControlRadius),
                        color = ElderlyColors.PrimarySoft,
                        contentColor = ElderlyColors.OnPrimarySoft,
                    ) {
                        Text(
                            text = "当前：${state.contextLabel}",
                            fontSize = ElderlySizes.BodyText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        Surface(
            onClick = onClose,
            shape = RoundedCornerShape(ElderlySizes.ControlRadius),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(if (compact) 52.dp else ElderlySizes.ButtonHeight),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "关闭语音助手",
                    modifier = Modifier.size(if (compact) 28.dp else 32.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyHint(compact: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ElderlySizes.ControlRadius),
        color = ElderlyColors.PrimarySoft,
        contentColor = ElderlyColors.OnPrimarySoft,
    ) {
        Text(
            text = "不用选问题，直接说话。\n例如：这个药怎么吃？过期了吗？\n也可以说：打开药箱、去录入药品。",
            fontSize = ElderlySizes.BodyText,
            lineHeight = if (compact) 30.sp else 32.sp,
            modifier = Modifier.padding(if (compact) 12.dp else 16.dp),
        )
    }
}

@Composable
private fun AssistantBubble(message: AssistantMessage, compact: Boolean) {
    val container = if (message.fromUser) ElderlyColors.PrimarySoft else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (message.fromUser) ElderlyColors.OnPrimarySoft else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .background(container, RoundedCornerShape(ElderlySizes.ControlRadius))
                .padding(
                    horizontal = 14.dp,
                    vertical = if (compact) 6.dp else 8.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (message.fromUser) "您说" else "助手",
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            Text(
                text = message.text,
                fontSize = ElderlySizes.BodyText,
                lineHeight = if (compact) 30.sp else 32.sp,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun PartialBubble(text: String, compact: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(ElderlySizes.ControlRadius),
            color = ElderlyColors.PrimarySoft,
            contentColor = ElderlyColors.OnPrimarySoft,
        ) {
            Text(
                text = "您说：$text",
                fontSize = ElderlySizes.BodyText,
                lineHeight = if (compact) 30.sp else 32.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = if (compact) 6.dp else 8.dp,
                ),
            )
        }
    }
}

@Composable
private fun StatusRow(state: AssistantUiState, compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 32.dp else 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.phase == AssistantPhase.THINKING) {
            CircularProgressIndicator(
                strokeWidth = 4.dp,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = statusText(state),
            fontSize = ElderlySizes.BodyText,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (state.error != null) {
                ElderlyColors.OnExpiredSoft
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private fun statusText(state: AssistantUiState): String = when (state.phase) {
    AssistantPhase.OFF -> "助手已关闭"
    AssistantPhase.LISTENING -> "正在听，请直接说出问题"
    AssistantPhase.THINKING -> "正在想，请稍等…"
    AssistantPhase.SPEAKING -> "正在回答，可点按钮打断"
    AssistantPhase.PAUSED -> state.error ?: "点下方按钮，重新开始对话"
}

private fun primaryButtonText(state: AssistantUiState): String = when (state.phase) {
    AssistantPhase.LISTENING -> "打断重说"
    AssistantPhase.THINKING -> "取消重说"
    AssistantPhase.SPEAKING -> "打断播报"
    AssistantPhase.PAUSED -> "点我重试"
    AssistantPhase.OFF -> "点我说话"
}

/** 与 ElderlySizes.COMPACT_HEIGHT_THRESHOLD_DP 同口径：低于 480dp 高度走紧凑密度。 */
private const val COMPACT_HEIGHT_DP = 480
