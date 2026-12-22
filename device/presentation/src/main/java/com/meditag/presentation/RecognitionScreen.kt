package com.meditag.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.usecase.TagTapIssue
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthErrorCard
import com.meditag.presentation.components.HealthGlyph
import com.meditag.presentation.components.HealthGlyphIcon
import com.meditag.presentation.components.HealthLoadingCard
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.HealthRing
import com.meditag.presentation.components.HealthTopBar
import com.meditag.presentation.components.LocalElderlyCompact
import com.meditag.presentation.components.expiryStatusVisual
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 识别页（iPhone 健康「指标详情」结构）：
 * 左卡用状态色圆环 + 大号药名 + 语义条表达「能不能吃」；
 * 右栏放「看说明书 / 返回主页」与全局语音助手引导条。
 * 碰一碰后零点击展示结果并在后台预取说明书要点；本页不再自动朗读，
 * 用药疑问由 APP 全局悬浮麦克风（[com.meditag.presentation.assistant.AssistantViewModel]）承接。
 */
@Composable
fun RecognitionScreen(
    viewModel: RecognitionViewModel,
    currentTagContent: () -> String?,
    currentTagUid: () -> String?,
    onBack: () -> Unit,
    /** 空白/外来标签：直达录入页，保存后自动进入写标签等待态。 */
    onRegisterAndWrite: () -> Unit,
    /** 档案与标签不一致：直达药箱详情里对应药板的重写等待态。 */
    onRewriteTag: (drugId: String, packId: String, boardId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
        ElderlyScreen {
            // 必须在 ElderlyScreen 内容 lambda 内读取：紧凑标记由外层根据可用高度提供
            val compact = LocalElderlyCompact.current
            HealthTopBar(title = "识别结果", onBack = onBack)

            when {
                state.loading -> HealthLoadingCard(text = "正在读取药品信息…", compact = compact)

                // 空白/外来标签是可恢复的分流场景：给「录入并写标签」主行动，而不是只报错误
                state.issue != null -> TagIssueContent(
                    issue = state.issue!!,
                    message = state.error,
                    compact = compact,
                    onRegisterAndWrite = onRegisterAndWrite,
                    onBack = onBack,
                )

                state.error != null -> HealthErrorCard(
                    title = "读取失败",
                    message = state.error.orEmpty(),
                    compact = compact,
                    onRetry = {
                        currentTagContent()?.let { raw ->
                            viewModel.retry(raw, currentTagUid())
                        }
                    },
                )

                state.medicineName != null -> ResultContent(
                    medicineName = state.medicineName.orEmpty(),
                    spec = state.spec,
                    producer = state.producer,
                    expiryDate = state.expiryDate,
                    boardLabel = state.boardLabel,
                    archiveNotice = state.archiveNotice,
                    mismatchWarning = state.mismatchWarning,
                    canRewrite = state.mismatchWarning != null &&
                        state.matchedDrugId != null &&
                        state.matchedPackId != null &&
                        state.matchedBoardId != null,
                    status = state.status,
                    compact = compact,
                    onOpenInstruction = viewModel::openInstruction,
                    onRewriteTag = {
                        val drugId = state.matchedDrugId
                        val packId = state.matchedPackId
                        val boardId = state.matchedBoardId
                        if (drugId != null && packId != null && boardId != null) {
                            onRewriteTag(drugId, packId, boardId)
                        }
                    },
                    onBack = onBack,
                )

                else -> EmptyCard(compact)
            }
        }

        if (state.showInstruction) {
            InstructionOverlay(state = state, viewModel = viewModel)
        }
    }
}

/**
 * 碰一碰分流卡：空白标签 / 非 MediTag 外来标签。
 * 主按钮一键去录入并在保存后自动武装写标签；外来标签需明确提示会覆盖原内容。
 */
@Composable
private fun TagIssueContent(
    issue: TagTapIssue,
    message: String?,
    compact: Boolean,
    onRegisterAndWrite: () -> Unit,
    onBack: () -> Unit,
) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp),
        ) {
            HealthRing(
                color = ElderlyColors.Recognize,
                ringSize = if (compact) 92.dp else 112.dp,
                strokeWidth = if (compact) 12.dp else 14.dp,
                trackColor = ElderlyColors.RecognizeSoft,
            ) {
                HealthGlyphIcon(HealthGlyph.Contactless, ElderlyColors.Recognize, size = if (compact) 38.dp else 46.dp)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (issue == TagTapIssue.EMPTY) "这张标签还是空白的" else "这张标签不是安心药盒标签",
                    fontSize = if (compact) 30.sp else 34.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = if (compact) 38.sp else 42.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = message ?: if (issue == TagTapIssue.EMPTY) {
                        "录入药品后贴一下手机，就能把药名和有效期写进标签"
                    } else {
                        "可以把它改写成安心药盒标签；标签上原有内容会被覆盖"
                    },
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HealthPillButton(
            text = "录入这盒药并写标签",
            onClick = onRegisterAndWrite,
            modifier = Modifier.fillMaxWidth(),
        )
        HealthPillButton(
            text = "返回主页",
            onClick = onBack,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun InstructionOverlay(
    state: RecognitionViewModel.UiState,
    viewModel: RecognitionViewModel,
) {
    val instruction = state.instruction
    if (instruction != null) {
        DrugInstructionPanel(
            instruction = instruction,
            onClose = viewModel::closeInstruction,
            loading = state.instructionLoading,
            onRetry = viewModel::retryInstruction,
        )
        return
    }
    HealthOverlayPanel(
        title = "药品说明书",
        onClose = viewModel::closeInstruction,
        footer = {
            HealthPillButton(
                text = if (state.instructionLoading) "正在查询…" else "重新查询",
                onClick = viewModel::retryInstruction,
                enabled = !state.instructionLoading,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HealthPillButton(
                text = "返回",
                onClick = viewModel::closeInstruction,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        HealthBanner(
            text = when {
                state.instructionLoading -> "正在查询说明书…"
                else -> state.instructionError ?: "说明书没查到，可点重新查询"
            },
            containerColor = if (state.instructionLoading) {
                ElderlyColors.PrimarySoft
            } else {
                ElderlyColors.ExpiringSoft
            },
            contentColor = if (state.instructionLoading) {
                ElderlyColors.OnPrimarySoft
            } else {
                ElderlyColors.OnExpiringSoft
            },
            icon = if (state.instructionLoading) null else Icons.Filled.Warning,
        )
        Text(
            text = "说明书要点由 AI 依据药名/包装码整理，非官方说明书；请以药盒内说明书和医嘱为准。",
            fontSize = ElderlySizes.BodyText,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyCard(compact: Boolean) {
    HealthCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp),
        ) {
            HealthRing(
                color = ElderlyColors.Recognize,
                ringSize = if (compact) 92.dp else 116.dp,
                strokeWidth = if (compact) 12.dp else 14.dp,
                trackColor = ElderlyColors.RecognizeSoft,
            ) {
                HealthGlyphIcon(HealthGlyph.Contactless, ElderlyColors.Recognize, size = if (compact) 38.dp else 46.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "请把贴有标签的药品靠近手机",
                    fontSize = if (compact) 30.sp else 34.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = if (compact) 38.sp else 42.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "碰一下马上显示药名、有效期和能不能吃；有疑问可点右下角麦克风直接问",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultContent(
    medicineName: String,
    spec: String?,
    producer: String?,
    expiryDate: String?,
    boardLabel: String?,
    archiveNotice: String?,
    mismatchWarning: String?,
    canRewrite: Boolean,
    status: ExpiryStatus,
    compact: Boolean,
    onOpenInstruction: () -> Unit,
    onRewriteTag: () -> Unit,
    onBack: () -> Unit,
) {
    val visual = expiryStatusVisual(status)

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            HealthCard(
                modifier = Modifier.weight(1.08f),
                contentPadding = if (compact) PaddingValues(16.dp) else PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 18.dp),
                ) {
                    HealthRing(
                        color = visual.solid,
                        ringSize = if (compact) 92.dp else 112.dp,
                        strokeWidth = if (compact) 12.dp else 14.dp,
                        trackColor = visual.soft,
                    ) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            tint = visual.solid,
                            modifier = Modifier.size(if (compact) 38.dp else 44.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
                    ) {
                        Text(
                            text = medicineName,
                            fontSize = if (compact) 34.sp else 40.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = if (compact) 40.sp else 46.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val details = listOfNotNull(
                            spec?.takeIf { it.isNotBlank() },
                            producer?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (details.isNotEmpty()) {
                            Text(
                                text = details,
                                fontSize = 24.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = "有效期至 ${expiryDate ?: "不清楚"}",
                                fontSize = 24.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        boardLabel?.let {
                            Text(
                                text = "药板 第 $it 板",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                HealthBanner(
                    text = visual.longLabel,
                    containerColor = visual.soft,
                    contentColor = visual.onSoft,
                    icon = visual.icon,
                )
                archiveNotice?.let {
                    HealthBanner(
                        text = it,
                        containerColor = ElderlyColors.PrimarySoft,
                        contentColor = ElderlyColors.OnPrimarySoft,
                        icon = Icons.Filled.Info,
                    )
                }
                mismatchWarning?.let {
                    HealthBanner(
                        text = it,
                        containerColor = ElderlyColors.ExpiringSoft,
                        contentColor = ElderlyColors.OnExpiringSoft,
                        icon = Icons.Filled.Warning,
                    )
                }
                // 不一致且已定位到具体药板：一键带药板上下文跳药箱并重写，老人不用层层找菜单
                if (mismatchWarning != null && canRewrite) {
                    HealthPillButton(
                        text = "立即重写这张标签",
                        onClick = onRewriteTag,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(0.92f),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                HealthBanner(
                    text = "有疑问？点屏幕右下角麦克风，直接说话问助手",
                    containerColor = ElderlyColors.PrimarySoft,
                    contentColor = ElderlyColors.OnPrimarySoft,
                    glyph = HealthGlyph.Mic,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HealthPillButton(
                        text = "看说明书",
                        onClick = onOpenInstruction,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = "返回主页",
                        onClick = onBack,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
