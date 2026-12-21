package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.model.DrugInstruction
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors
import com.meditag.presentation.theme.ElderlySizes

/**
 * 药品说明书全屏面板（应用内遮罩，不用 Dialog 窗口，避开 MIUI 横屏/键盘裁切坑）。
 *
 * 与支付宝「扫码出药品信息」的差别必须如实说明：内容由 AI 依据药名/包装码实时整理，
 * **不是官方说明书数据库**，界面顶部常驻免责条；低置信度再叠一条「把握不大，请核对」。
 * 说明书只展示，不写档案、不写 NFC 标签、不提供剂量或诊断结论。
 */
@Composable
fun DrugInstructionPanel(
    instruction: DrugInstruction,
    onClose: () -> Unit,
    loading: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    BackHandler(onBack = onClose)
    val scrollState = rememberScrollState()
    val sections = instructionSections(instruction)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(ElderlySizes.CardRadius),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "药品说明书",
                        fontSize = ElderlySizes.CardTitleText,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "关闭",
                        fontSize = ElderlySizes.BodyText,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = onClose)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.widthIn(max = ElderlySizes.ContentMaxWidth)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            if (instruction.confidence < LOW_CONFIDENCE) {
                                HealthBanner(
                                    text = "这次信息把握不大，请一定核对药盒说明书",
                                    containerColor = ElderlyColors.ExpiredSoft,
                                    contentColor = ElderlyColors.OnExpiredSoft,
                                    icon = Icons.Filled.Warning,
                                )
                            }
                            if (sections.isEmpty()) {
                                Text(
                                    text = "没有查到说明书要点，可点「重新查询」或手动核对药盒说明书",
                                    fontSize = ElderlySizes.BodyText,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            sections.forEach { (label, value) ->
                                HealthCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 16.dp,
                                        vertical = 10.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = ElderlySizes.BodyText,
                                        fontWeight = FontWeight.Bold,
                                        color = ElderlyColors.OnPrimarySoft,
                                    )
                                    Text(
                                        text = value,
                                        fontSize = ElderlySizes.BodyText,
                                        lineHeight = 32.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }
        }
    }
}

private const val LOW_CONFIDENCE = 0.5f

/** 说明书要点按固定顺序取非空字段（说明书全屏面板与识别结果页共用）。 */
internal fun instructionSections(instruction: DrugInstruction): List<Pair<String, String>> =
    DrugInstruction.CONTENT_FIELDS.mapNotNull { key ->
        instruction.field(key)?.takeIf { it.isNotBlank() }?.let { SECTION_LABELS.getValue(key) to it }
    }

internal val SECTION_LABELS: Map<String, String> = mapOf(
    "name" to "药品名称",
    "genericName" to "通用名",
    "spec" to "规格",
    "manufacturer" to "生产厂家",
    "approvalNumber" to "批准文号",
    "indications" to "适应症",
    "usage" to "用法用量",
    "adverseReactions" to "不良反应",
    "contraindications" to "禁忌",
    "precautions" to "注意事项",
    "storage" to "贮藏",
)
