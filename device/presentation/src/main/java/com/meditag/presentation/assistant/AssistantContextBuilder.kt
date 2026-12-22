package com.meditag.presentation.assistant

import com.meditag.domain.ai.AssistantPrompt
import com.meditag.domain.model.AssistantInventoryItem
import com.meditag.domain.model.AssistantMedicineFocus
import com.meditag.domain.model.AssistantPage
import com.meditag.domain.model.AssistantPageContext
import com.meditag.domain.model.DrugInstruction
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.InventoryViewModel
import com.meditag.presentation.RecognitionViewModel

/**
 * 各页面 ViewModel 的状态快照集合（由 MainActivity 在 Compose 中收集后推送）。
 * 三个页面状态均可空：未创建/未推送时按无该页面数据处理。
 */
data class AssistantScreenSnapshots(
    val page: AssistantPage = AssistantPage.UNKNOWN,
    val entry: EntryViewModel.UiState? = null,
    val recognition: RecognitionViewModel.UiState? = null,
    val inventory: InventoryViewModel.UiState? = null,
)

/**
 * 把四个页面的不可变 UiState 纯函数式映射为助手领域上下文（可单测，无 Android 依赖）。
 *
 * 焦点药品优先级遵循规格 FR-11：碰一碰识别页 → 药箱详情选中批次 → 录入表单/AI 候选。
 * 只映射文本与说明书要点，绝不携带照片字节、原始 NFC 载荷或密钥。
 */
object AssistantContextBuilder {

    fun build(snapshots: AssistantScreenSnapshots): AssistantPageContext {
        val page = snapshots.page
        val inventoryState = snapshots.inventory
        val focus = resolveFocus(snapshots)
        return AssistantPageContext(
            page = page,
            focus = focus,
            inventoryTotal = inventoryState?.summary?.total ?: 0,
            inventoryExpired = inventoryState?.summary?.expired ?: 0,
            inventoryExpiring = inventoryState?.summary?.expiring ?: 0,
            inventoryValid = inventoryState?.summary?.valid ?: 0,
            inventoryUnknown = inventoryState?.summary?.unknown ?: 0,
            inventoryItems = inventoryState?.allItems.orEmpty().map { group ->
                AssistantInventoryItem(
                    name = group.drug.name,
                    spec = group.drug.spec,
                    expiryDate = group.mostUrgentExpiryDate,
                    statusLabel = AssistantPrompt.expiryStatusLabel(group.status),
                    packCount = group.packs.size,
                    boardCount = group.packs.sumOf { it.pack.boards.size },
                )
            },
            transientHint = resolveHint(snapshots),
        )
    }

    /** 面板上下文 Chip 文案：「页面名 · 焦点药名」，无焦点时只显示页面名。 */
    fun labelOf(context: AssistantPageContext): String {
        val name = context.focus?.name?.takeIf { it.isNotBlank() }
        return if (name == null) context.page.label else "${context.page.label} · $name"
    }

    /**
     * 焦点严格按「当前所在页面」选取，避免离开页面后 ViewModel 残留状态跨页污染上下文：
     * RECOGNITION 页 → 当前标签药品；INVENTORY 页 → 详情选中批次；
     * ENTRY 页 → 录入表单/AI 候选；HOME/UNKNOWN → 无焦点（仍可使用全局库存数据）。
     */
    private fun resolveFocus(snapshots: AssistantScreenSnapshots): AssistantMedicineFocus? =
        when (snapshots.page) {
            AssistantPage.RECOGNITION -> recognitionFocus(snapshots.recognition)
            AssistantPage.INVENTORY -> inventoryFocus(snapshots.inventory)
            AssistantPage.ENTRY -> entryFocus(snapshots.entry)
            AssistantPage.HOME,
            AssistantPage.UNKNOWN,
            -> null
        }

    private fun recognitionFocus(state: RecognitionViewModel.UiState?): AssistantMedicineFocus? {
        if (state == null || state.medicineName.isNullOrBlank()) return null
        return AssistantMedicineFocus(
            name = state.medicineName,
            spec = state.spec,
            producer = state.producer,
            productionDate = state.productionDate,
            expiryDate = state.expiryDate,
            traceCode = state.traceCode,
            boardLabel = state.boardLabel,
            statusLabel = AssistantPrompt.expiryStatusLabel(state.status),
            instructionSections = sectionsOf(state.instruction),
        )
    }

    private fun inventoryFocus(state: InventoryViewModel.UiState?): AssistantMedicineFocus? {
        val group = state?.selected ?: return null
        val packItem = state.selectedPackItem ?: return null
        return AssistantMedicineFocus(
            name = group.drug.name,
            spec = group.drug.spec,
            producer = group.drug.producer,
            productionDate = packItem.pack.productionDate,
            expiryDate = packItem.pack.expiryDate,
            traceCode = packItem.pack.traceCode,
            statusLabel = AssistantPrompt.expiryStatusLabel(packItem.status),
        )
    }

    private fun entryFocus(state: EntryViewModel.UiState?): AssistantMedicineFocus? {
        if (state == null) return null
        val name = state.name.trim().ifBlank { state.aiCandidate?.name?.trim().orEmpty() }
        if (name.isBlank()) return null
        return AssistantMedicineFocus(
            name = name,
            productionDate = state.productionDate.trim().ifBlank { state.aiCandidate?.productionDate },
            expiryDate = state.expiryDate.trim().ifBlank { state.aiCandidate?.expiryDate },
            traceCode = state.scannedCode ?: state.aiCandidate?.traceCode,
            instructionSections = sectionsOf(state.instruction),
        )
    }

    private fun resolveHint(snapshots: AssistantScreenSnapshots): String? = when (snapshots.page) {
        AssistantPage.RECOGNITION ->
            if (snapshots.recognition?.loading == true) "正在读取标签药品信息" else null
        AssistantPage.ENTRY -> snapshots.entry?.let { state ->
            when {
                state.captureMode ->
                    if (state.videoRecording) "正在录制药盒 360° 视频" else "正在准备视频采集"
                state.awaitingTagWrite -> "正在等待写入 NFC 标签"
                else -> null
            }
        }
        AssistantPage.INVENTORY ->
            if (snapshots.inventory?.awaitingTagWrite == true) "正在等待写入 NFC 标签" else null
        AssistantPage.HOME,
        AssistantPage.UNKNOWN,
        -> null
    }

    private fun sectionsOf(instruction: DrugInstruction?): Map<String, String> {
        if (instruction == null) return emptyMap()
        return DrugInstruction.CONTENT_FIELDS.mapNotNull { key ->
            instruction.field(key)?.takeIf { it.isNotBlank() }?.let { key to it }
        }.toMap()
    }
}
