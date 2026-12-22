package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.model.DrugInstruction
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthInstructionSections
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.healthOverlayBackdrop
import com.meditag.presentation.components.instructionSections
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 药品说明书全屏面板（应用内遮罩，不用 Dialog 窗口，避开 MIUI 横屏/键盘裁切坑）。
 *
 * 与支付宝「扫码出药品信息」的差别必须如实说明：内容由 AI 依据药名/包装码实时整理，
 * **不是官方说明书数据库**，界面常驻免责条；低置信度再叠一条「把握不大，请核对」。
 * 说明书只展示，不写档案、不写 NFC 标签、不提供剂量或诊断结论。
 *
 * 横屏紧凑模式（高度 < 480dp）改为「左侧固定操作栏 + 右侧全高滚动内容」：
 * 免责说明与按钮收进侧栏，不再占用纵向阅读空间，同样屏高可看到更多说明书条目。
 */
@Composable
fun DrugInstructionPanel(
    instruction: DrugInstruction,
    onClose: () -> Unit,
    loading: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val compactLandscape = configuration.screenHeightDp < ElderlySizes.COMPACT_HEIGHT_THRESHOLD_DP
    if (compactLandscape) {
        LandscapeInstructionPanel(
            instruction = instruction,
            onClose = onClose,
            loading = loading,
            onRetry = onRetry,
        )
        return
    }
    HealthOverlayPanel(
        title = "药品说明书",
        onClose = onClose,
        footer = {
            if (onRetry != null) {
                HealthPillButton(
                    text = if (loading) "正在查询…" else "重新查询",
                    onClick = onRetry,
                    enabled = !loading,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            HealthPillButton(
                text = "返回录入",
                onClick = onClose,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        HealthBanner(
            text = "由 AI 依据药名/包装码整理，非官方说明书；请以药盒内说明书和医嘱为准",
            containerColor = ElderlyColors.ExpiringSoft,
            contentColor = ElderlyColors.OnExpiringSoft,
            icon = Icons.Filled.Warning,
        )
        if (loading) {
            HealthBanner(
                text = "正在查询说明书…",
                containerColor = ElderlyColors.PrimarySoft,
                contentColor = ElderlyColors.OnPrimarySoft,
            )
        }
        if (instruction.confidence < DrugInstruction.LOW_CONFIDENCE) {
            HealthBanner(
                text = "这次信息把握不大，请一定核对药盒说明书",
                containerColor = ElderlyColors.ExpiredSoft,
                contentColor = ElderlyColors.OnExpiredSoft,
                icon = Icons.Filled.Warning,
            )
        }
        InstructionSectionsBody(instruction = instruction)
    }
}

/** 横屏紧凑布局：左侧标题/免责/低置信度/操作按钮，右侧全高可滚动说明书要点。 */
@Composable
private fun LandscapeInstructionPanel(
    instruction: DrugInstruction,
    onClose: () -> Unit,
    loading: Boolean,
    onRetry: (() -> Unit)?,
) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(
        modifier = Modifier.healthOverlayBackdrop(),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxHeight < ElderlySizes.COMPACT_HEIGHT_THRESHOLD_DP.dp
        CompositionLocalProvider(LocalElderlyCompact provides compact) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(ElderlySizes.CardRadius),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(ElderlySizes.LandscapeSidebarWidth)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(ElderlySizes.CompactOverlayHeaderHeight),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "药品说明书",
                                    fontSize = ElderlySizes.CardTitleText,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .clickable(onClick = onClose)
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "关闭",
                                        fontSize = ElderlySizes.BodyText,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LandscapeDisclaimer()
                                if (instruction.confidence < DrugInstruction.LOW_CONFIDENCE) {
                                    HealthBanner(
                                        text = "这次信息把握不大，请一定核对药盒说明书",
                                        containerColor = ElderlyColors.ExpiredSoft,
                                        contentColor = ElderlyColors.OnExpiredSoft,
                                        icon = Icons.Filled.Warning,
                                    )
                                }
                            }
                            if (onRetry != null) {
                                HealthPillButton(
                                    text = if (loading) "正在查询…" else "重新查询",
                                    onClick = onRetry,
                                    enabled = !loading,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            HealthPillButton(
                                text = "返回录入",
                                onClick = onClose,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (loading) {
                                HealthBanner(
                                    text = "正在查询说明书…",
                                    containerColor = ElderlyColors.PrimarySoft,
                                    contentColor = ElderlyColors.OnPrimarySoft,
                                )
                            }
                            InstructionSectionsBody(instruction = instruction)
                        }
                    }
                }
            }
        }
    }
}

/** 横屏侧栏免责提示：保留完整含义，压缩为短句与紧凑内边距，避免占用右侧阅读高度。 */
@Composable
private fun LandscapeDisclaimer() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ElderlySizes.ControlRadius))
            .background(ElderlyColors.ExpiringSoft)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = ElderlyColors.OnExpiringSoft,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = "由 AI 整理，非官方说明书；请以药盒内说明书和医嘱为准",
            fontSize = ElderlySizes.BodyText,
            lineHeight = 28.sp,
            color = ElderlyColors.OnExpiringSoft,
        )
    }
}

@Composable
private fun InstructionSectionsBody(instruction: DrugInstruction) {
    if (instructionSections(instruction).isEmpty()) {
        Text(
            text = "没有查到说明书要点，可点「重新查询」或手动核对药盒说明书",
            fontSize = ElderlySizes.BodyText,
            lineHeight = 30.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        HealthInstructionSections(instruction = instruction, modifier = Modifier.fillMaxWidth())
    }
}
