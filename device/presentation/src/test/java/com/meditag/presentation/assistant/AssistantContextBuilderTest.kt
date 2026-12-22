package com.meditag.presentation.assistant

import com.meditag.domain.model.AssistantPage
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Board
import com.meditag.domain.model.Pack
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.usecase.InventoryGroupItem
import com.meditag.domain.usecase.InventoryPackItem
import com.meditag.domain.usecase.InventorySummary
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.InventoryViewModel
import com.meditag.presentation.RecognitionViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantContextBuilderTest {

    @Test
    fun `recognition focus wins over inventory and entry`() {
        val snapshots = AssistantScreenSnapshots(
            page = AssistantPage.RECOGNITION,
            recognition = RecognitionViewModel.UiState(
                medicineName = "布洛芬",
                spec = "0.2g",
                expiryDate = "2027-01",
                status = ExpiryStatus.EXPIRING,
                boardLabel = "1/2",
                instruction = DrugInstruction(usage = "饭后服用"),
            ),
            inventory = inventoryState(drugName = "对乙酰氨基酚"),
            entry = EntryViewModel.UiState(name = "阿司匹林"),
        )

        val context = AssistantContextBuilder.build(snapshots)

        assertEquals(AssistantPage.RECOGNITION, context.page)
        assertEquals("布洛芬", context.focus?.name)
        assertEquals("0.2g", context.focus?.spec)
        assertEquals("1/2", context.focus?.boardLabel)
        assertEquals("饭后服用", context.focus?.instructionSections?.get("usage"))
        assertEquals(1, context.inventoryTotal)
        assertEquals("对乙酰氨基酚", context.inventoryItems.single().name)
    }

    @Test
    fun `inventory selected pack maps to focus with board aggregation`() {
        val context = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.INVENTORY,
                inventory = inventoryState(drugName = "布洛芬"),
            ),
        )

        assertEquals("布洛芬", context.focus?.name)
        assertEquals("0.2g", context.focus?.spec)
        assertEquals("2027-01", context.focus?.expiryDate)
        assertEquals(ExpiryStatus.EXPIRING.let {
            com.meditag.domain.ai.AssistantPrompt.expiryStatusLabel(it)
        }, context.focus?.statusLabel)
        val item = context.inventoryItems.single()
        assertEquals(2, item.packCount)
        assertEquals(3, item.boardCount)
        assertEquals(1, context.inventoryExpiring)
        assertEquals(1, context.inventoryValid)
    }

    @Test
    fun `entry form and AI candidate fill focus and capture hint`() {
        val context = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.ENTRY,
                entry = EntryViewModel.UiState(
                    name = "",
                    productionDate = "",
                    expiryDate = "",
                    aiCandidate = MedicineCandidate(
                        name = "维生素C片",
                        productionDate = "2025-01",
                        expiryDate = "2027-01",
                        traceCode = "T-1",
                    ),
                    instruction = DrugInstruction(precautions = "按说明书服用"),
                    captureMode = true,
                    videoRecording = true,
                ),
            ),
        )

        assertEquals("维生素C片", context.focus?.name)
        assertEquals("2025-01", context.focus?.productionDate)
        assertEquals("2027-01", context.focus?.expiryDate)
        assertEquals("T-1", context.focus?.traceCode)
        assertEquals("按说明书服用", context.focus?.instructionSections?.get("precautions"))
        assertTrue(context.transientHint.orEmpty().contains("360"))
    }

    @Test
    fun `empty snapshots yield unknown page and null focus`() {
        val context = AssistantContextBuilder.build(AssistantScreenSnapshots())

        assertEquals(AssistantPage.UNKNOWN, context.page)
        assertNull(context.focus)
        assertEquals(0, context.inventoryTotal)
        assertTrue(context.inventoryItems.isEmpty())
        assertNull(context.transientHint)
    }

    @Test
    fun `stale recognition state does not become focus on other pages`() {
        val staleRecognition = RecognitionViewModel.UiState(
            medicineName = "旧识别药",
            expiryDate = "2099-01",
        )

        val home = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.HOME,
                recognition = staleRecognition,
            ),
        )
        assertNull("首页不应携带识别页残留焦点", home.focus)

        val inventory = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.INVENTORY,
                recognition = staleRecognition,
                inventory = inventoryState(drugName = "布洛芬"),
            ),
        )
        assertEquals("药箱页焦点必须是当前选中批次", "布洛芬", inventory.focus?.name)

        val entry = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.ENTRY,
                recognition = staleRecognition,
                entry = EntryViewModel.UiState(name = "录入中的药"),
            ),
        )
        assertEquals("录入页焦点必须是表单药品", "录入中的药", entry.focus?.name)
    }

    @Test
    fun `label combines page label and focus name`() {
        val context = AssistantContextBuilder.build(
            AssistantScreenSnapshots(
                page = AssistantPage.INVENTORY,
                inventory = inventoryState(drugName = "布洛芬"),
            ),
        )
        assertEquals("我的药箱页 · 布洛芬", AssistantContextBuilder.labelOf(context))
        assertEquals(
            "首页",
            AssistantContextBuilder.labelOf(
                AssistantContextBuilder.build(AssistantScreenSnapshots(page = AssistantPage.HOME)),
            ),
        )
    }

    private fun inventoryState(drugName: String): InventoryViewModel.UiState {
        val pack1 = Pack(
            id = "p1",
            drugId = "d1",
            expiryDate = "2027-01",
            boards = listOf(Board("b1", 1), Board("b2", 2)),
        )
        val pack2 = Pack(
            id = "p2",
            drugId = "d1",
            expiryDate = "2028-01",
            boards = listOf(Board("b3", 1)),
        )
        val group = InventoryGroupItem(
            drug = Drug(id = "d1", name = drugName, spec = "0.2g"),
            packs = listOf(
                InventoryPackItem(pack1, ExpiryStatus.EXPIRING),
                InventoryPackItem(pack2, ExpiryStatus.VALID),
            ),
        )
        return InventoryViewModel.UiState(
            allItems = listOf(group),
            summary = InventorySummary(total = 1, expiring = 1, valid = 1),
            selected = group,
            selectedPackId = "p1",
        )
    }
}
