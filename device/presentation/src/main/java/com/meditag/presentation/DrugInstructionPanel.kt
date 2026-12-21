package com.meditag.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.meditag.domain.model.DrugInstruction
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthInstructionSections
import com.meditag.presentation.components.HealthOverlayPanel
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.components.instructionSections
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
        if (instructionSections(instruction).isEmpty()) {
            Text(
                text = "没有查到说明书要点，可点「重新查询」或手动核对药盒说明书",
                fontSize = ElderlySizes.BodyText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            HealthInstructionSections(instruction = instruction, modifier = Modifier.fillMaxWidth())
        }
    }
}
