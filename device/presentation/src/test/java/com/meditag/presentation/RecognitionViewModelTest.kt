package com.meditag.presentation

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.domain.usecase.TagTapIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 识别结果状态机守门测试（纯 JVM，单机模式）：
 * 1. 新版自包含 NFC 载荷展示药名/规格/厂家/板号；
 * 2. 按标签 UID 定位本地 板→Pack→Drug，展示同药其他盒/板数，档案与标签不一致时提示重写；
 * 3. 旧版纯 UID 标签不再反查兜底，统一提示不是 MediTag 标签；
 * 4. 说明书要点后台预取、可打开/关闭/重试。
 * 自动播报与问答已移除（由全局助手承接），相关断言一并下线。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecognitionViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `self contained payload shows medicine fields and status`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药",
            expiryDate = "2099-12",
            boardLabel = "1/3",
        ).encode()

        viewModel.loadByTagContent(payload)

        val state = viewModel.uiState.value
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals("阿托伐他汀钙片", state.medicineName)
        assertEquals("20mg", state.spec)
        assertEquals("辉瑞制药", state.producer)
        assertEquals("2099-12", state.expiryDate)
        assertEquals("1/3", state.boardLabel)
        assertEquals(ExpiryStatus.VALID, state.status)
        assertEquals("未提供 UID 时不查本地档案", 0, repository.resolveCalls)
        assertEquals("本机药箱里没有找到这盒药的记录，仅按标签内容显示", state.archiveNotice)
        assertNull(state.mismatchWarning)
    }

    @Test
    fun `tag uid locates local board and shows same drug other packs and boards`() {
        val drug = Drug(id = "d1", name = "阿托伐他汀钙片", spec = "20mg", producer = "辉瑞制药")
        val currentPack = Pack(
            id = "p1",
            drugId = "d1",
            productionDate = "2025-03",
            expiryDate = "2099-12",
            traceCode = "6901234567890",
            boards = listOf(Board("b1", 1, "04A1B2C3"), Board("b2", 2, null), Board("b3", 3, null)),
        )
        val otherPack = Pack(
            id = "p2",
            drugId = "d1",
            expiryDate = "2099-12",
            boards = listOf(Board("b4", 1, "UID-4")),
        )
        val repository = FakeRepository(
            byUid = mapOf("04A1B2C3" to TaggedMedicine(drug, currentPack, currentPack.boards.first())),
            library = MedicineLibrary(drugs = listOf(drug), packs = listOf(currentPack, otherPack)),
        )
        val viewModel = createViewModel(repository)
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药",
            productionDate = "2025-03",
            expiryDate = "2099-12",
            traceCode = "6901234567890",
            boardLabel = "1/3",
        ).encode()

        viewModel.loadByTagContent(payload, tagUid = "04A1B2C3")

        val state = viewModel.uiState.value
        assertEquals("这种药药箱里还有 1 盒，共 4 板（已贴 2 板）", state.archiveNotice)
        assertNull(state.mismatchWarning)
        assertEquals("d1", state.matchedDrugId)
        assertEquals("p1", state.matchedPackId)
        assertEquals("b1", state.matchedBoardId)
        assertEquals(1, repository.resolveCalls)
    }

    @Test
    fun `archive mismatch warns to rewrite tag`() {
        val drug = Drug(id = "d1", name = "阿托伐他汀钙片", spec = "20mg", producer = "辉瑞制药")
        val changedPack = Pack(
            id = "p1",
            drugId = "d1",
            productionDate = "2025-03",
            expiryDate = "2026-01",
            traceCode = "6901234567890",
            boards = listOf(Board("b1", 1, "04A1B2C3")),
        )
        val repository = FakeRepository(
            byUid = mapOf("04A1B2C3" to TaggedMedicine(drug, changedPack, changedPack.boards.first())),
            library = MedicineLibrary(drugs = listOf(drug), packs = listOf(changedPack)),
        )
        val viewModel = createViewModel(repository)
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药",
            productionDate = "2025-03",
            expiryDate = "2099-12",
            traceCode = "6901234567890",
            boardLabel = "1/1",
        ).encode()

        viewModel.loadByTagContent(payload, tagUid = "04A1B2C3")

        val state = viewModel.uiState.value
        assertEquals("本机档案和这张标签内容不一致，建议重新写入标签", state.mismatchWarning)
        assertEquals("不一致时重写按钮需要三个 id 直达药板", Triple("d1", "p1", "b1"),
            Triple(state.matchedDrugId, state.matchedPackId, state.matchedBoardId))
    }

    @Test
    fun `legacy uid tag is rejected without local lookup`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)

        viewModel.loadByTagContent(" 04A1B2C3 ", tagUid = "04A1B2C3")

        val state = viewModel.uiState.value
        assertEquals(ReadTaggedMedicine.NOT_MEDI_TAG_MESSAGE, state.error)
        assertEquals(TagTapIssue.UNSUPPORTED, state.issue)
        assertEquals("04A1B2C3", state.tagUid)
        assertNull(state.medicineName)
        assertEquals("不再做 UID 反查兜底", 0, repository.resolveCalls)
    }

    @Test
    fun `blank tag content gives explicit empty issue`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)

        viewModel.loadByTagContent("   ", tagUid = "TAG-UID")

        val state = viewModel.uiState.value
        assertEquals(ReadTaggedMedicine.EMPTY_TAG_MESSAGE, state.error)
        assertEquals(TagTapIssue.EMPTY, state.issue)
        assertEquals("TAG-UID", state.tagUid)
        assertNull(state.medicineName)
        assertEquals(0, repository.resolveCalls)
    }

    @Test
    fun `instruction is prefetched and can be opened and closed`() {
        val instruction = DrugInstruction(name = "布洛芬", usage = "饭后服用", confidence = 0.9f)
        val viewModel = createViewModel(
            drugInfo = object : DrugInfoRepository {
                override suspend fun lookup(name: String?, code: String?): DrugInstruction = instruction
            },
        )

        viewModel.loadByTagContent(NfcMedicinePayload(name = "布洛芬", expiryDate = "2099-01").encode())

        assertEquals(instruction, viewModel.uiState.value.instruction)
        assertFalse(viewModel.uiState.value.instructionLoading)
        assertNull(viewModel.uiState.value.instructionError)

        viewModel.openInstruction()
        assertTrue(viewModel.uiState.value.showInstruction)
        viewModel.closeInstruction()
        assertFalse(viewModel.uiState.value.showInstruction)
    }

    private fun createViewModel(
        repository: MedicineRepository = FakeRepository(),
        drugInfo: DrugInfoRepository = object : DrugInfoRepository {
            override suspend fun lookup(name: String?, code: String?): DrugInstruction? = null
        },
    ) = RecognitionViewModel(
        readTaggedMedicine = ReadTaggedMedicine(repository),
        lookupDrugInstruction = LookupDrugInstruction(drugInfo),
    )

    private class FakeRepository(
        private val byUid: Map<String, TaggedMedicine> = emptyMap(),
        private val library: MedicineLibrary = MedicineLibrary(),
    ) : MedicineRepository {
        var resolveCalls = 0

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? {
            resolveCalls += 1
            return byUid[uid]
        }

        override suspend fun loadLibrary(): MedicineLibrary = library

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>) =
            error("不应触发")
    }
}
