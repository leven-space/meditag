package com.meditag.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.config.GeneralSettings
import com.meditag.domain.config.VoiceOption
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 统一设置浮层（首页齿轮入口）：
 * 1) 过期/临期提醒开关与每日检查时刻（±大按钮步进，分钟 5 分钟粒度）；
 * 2) 语音助手语速与音色（可试听）；
 * 3) 下钻到既有 AI 模型/密钥设置浮层。
 *
 * 编辑只改 VM 草稿，点「保存设置」才落盘并重建闹钟；权限申请在打开提醒开关时即时发起。
 */
@Composable
fun GeneralSettingsDialog(
    viewModel: GeneralSettingsViewModel,
    onDismiss: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.reload() }

    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 无论授权与否都允许保存；未授权时通知不展示，用户可在系统设置补齐 */ }

    fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    HealthOverlayPanel(
        title = "设置",
        onClose = onDismiss,
        footer = {
            HealthPillButton(
                text = "关闭",
                onClick = onDismiss,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HealthPillButton(
                text = "保存设置",
                onClick = viewModel::save,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AiSettingsEntryCard(onClick = onOpenAiSettings)

            state.infoMessage?.let {
                HealthBanner(
                    text = it,
                    containerColor = ElderlyColors.ValidSoft,
                    contentColor = ElderlyColors.OnValidSoft,
                )
            }
            state.errorMessage?.let {
                HealthBanner(
                    text = it,
                    containerColor = ElderlyColors.ExpiredSoft,
                    contentColor = ElderlyColors.OnExpiredSoft,
                )
            }

            SettingsSectionCard(title = "过期提醒") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "每天提醒药品过期/临期",
                            fontSize = ElderlySizes.BodyText,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "关闭后不再安排每日检查",
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.reminderEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasNotificationPermission()) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.setReminderEnabled(enabled)
                        },
                    )
                }

                if (state.reminderEnabled) {
                    TimePickerRow(
                        hour = state.reminderHour,
                        minute = state.reminderMinute,
                        onHourStep = viewModel::stepReminderHour,
                        onMinuteStep = viewModel::stepReminderMinute,
                    )
                    HealthPillButton(
                        text = "立即检查并发一条提醒通知",
                        onClick = viewModel::sendTestReminder,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            SettingsSectionCard(title = "语音助手") {
                Text(
                    text = "播报语速：${"%.2f".format(state.speechRate)} 倍",
                    fontSize = ElderlySizes.BodyText,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "慢",
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = state.speechRate,
                        onValueChange = viewModel::setSpeechRate,
                        valueRange = GeneralSettings.MIN_SPEECH_RATE..GeneralSettings.MAX_SPEECH_RATE,
                        steps = SPEECH_RATE_STEPS,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                    )
                    Text(
                        text = "快",
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = "播报音色",
                    fontSize = ElderlySizes.BodyText,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                GeneralSettings.KNOWN_VOICES.forEach { option ->
                    VoiceOptionRow(
                        option = option,
                        selected = state.voiceId == option.id,
                        onClick = { viewModel.setVoice(option.id) },
                    )
                }
                HealthPillButton(
                    text = if (state.previewing) "正在试听…" else "试听当前语速和音色",
                    onClick = viewModel::previewVoice,
                    enabled = !state.previewing,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 顶部「AI 识别与密钥」入口卡：下钻到原 AiSettingsDialog 对应的浮层。 */
@Composable
private fun AiSettingsEntryCard(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ElderlySizes.CardRadius))
            .background(ElderlyColors.RecognizeSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(ElderlyColors.Recognize),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "AI 识别与密钥设置",
                fontSize = (ElderlySizes.BodyText.value + 2f).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "DashScope 密钥、接口地址、模型、识别参数与连接测试",
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "打开 AI 设置",
            tint = ElderlyColors.Recognize,
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ElderlySizes.CardRadius))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = 1.dp,
                color = ElderlyColors.CardBorder,
                shape = RoundedCornerShape(ElderlySizes.CardRadius),
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

/** 老人友好的时刻选择：小时/分钟各一组「− 数值 ＋」大按钮，中间冒号分隔。 */
@Composable
private fun TimePickerRow(
    hour: Int,
    minute: Int,
    onHourStep: (Int) -> Unit,
    onMinuteStep: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        TimeUnitStepper(value = GeneralSettings.formatHourMinute(hour, 0).substringBefore(':'), label = "时", onStep = onHourStep)
        Text(
            text = "：",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        TimeUnitStepper(
            value = GeneralSettings.formatHourMinute(0, minute).substringAfter(':'),
            label = "分",
            onStep = onMinuteStep,
        )
    }
}

@Composable
private fun TimeUnitStepper(
    value: String,
    label: String,
    onStep: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StepButton(text = "−", onClick = { onStep(-1) })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                color = ElderlyColors.Recognize,
            )
            Text(
                text = label,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StepButton(text = "＋", onClick = { onStep(1) })
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun VoiceOptionRow(
    option: VoiceOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
            .then(
                if (selected) {
                    Modifier.background(ElderlyColors.RecognizeSoft)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.background(ElderlyColors.Recognize)
                    } else {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Text(text = "✓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.displayName,
                fontSize = ElderlySizes.BodyText,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = option.description,
                fontSize = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Slider 的离散刻度数：区间 0.75–1.5、步长 0.05 → 15 段，刻度点（不含两端）14 个。 */
private val SPEECH_RATE_STEPS =
    ((GeneralSettings.MAX_SPEECH_RATE - GeneralSettings.MIN_SPEECH_RATE) / GeneralSettings.RATE_STEP).toInt() - 1
