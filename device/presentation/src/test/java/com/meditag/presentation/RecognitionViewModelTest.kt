package com.meditag.presentation

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineQaRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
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
 * 识别播报状态机守门测试（纯 JVM，单机模式）：
 * 1. 新版自包含 NFC 载荷展示药名/规格/厂家/板号并自动播报；
 * 2. 按标签 UID 定位本地 板→Pack→Drug，展示同药其他盒/板数，档案与标签不一致时提示重写；
 * 3. 旧版纯 UID 标签不再反查兜底，统一提示不是 MediTag 标签；
 * 4. 「再听一遍」重念同一句不重新解析；「正在朗读」状态随 TTS 回调收起。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecognitionViewModelTest {

    private lateinit var voice: ControllableVoiceGuide

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        voice = ControllableVoiceGuide(autoFinish = false)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `self contained payload shows medicine fields status and announces automatically`() {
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
        assertEquals(1, voice.spoken.size)
        assertTrue(voice.spoken.first().contains("阿托伐他汀钙片"))
        assertTrue(voice.spoken.first().contains("可以放心使用"))
        assertTrue("TTS 未播完前保持正在朗读", state.announcing)
    }

    @Test
    fun `announcing clears when tts reports done`() {
        val viewModel = createViewModel()
        viewModel.loadByTagContent(NfcMedicinePayload(name = "布洛芬", expiryDate = "2000-01").encode())

        assertEquals(ExpiryStatus.EXPIRED, viewModel.uiState.value.status)
        assertTrue(viewModel.uiState.value.announcing)

        voice.finishLast()

        assertFalse(viewModel.uiState.value.announcing)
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
        assertEquals(1, repository.resolveCalls)
        assertTrue(voice.spoken.single().contains("阿托伐他汀钙片"))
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

        assertEquals("本机档案和这张标签内容不一致，建议重新写入标签", viewModel.uiState.value.mismatchWarning)
    }

    @Test
    fun `legacy uid tag is rejected without local lookup`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)

        viewModel.loadByTagContent(" 04A1B2C3 ", tagUid = "04A1B2C3")

        val state = viewModel.uiState.value
        assertEquals(ReadTaggedMedicine.NOT_MEDI_TAG_MESSAGE, state.error)
        assertNull(state.medicineName)
        assertEquals(ReadTaggedMedicine.NOT_MEDI_TAG_MESSAGE, voice.spoken.single())
        assertEquals("不再做 UID 反查兜底", 0, repository.resolveCalls)
    }

    @Test
    fun `blank tag content gives explicit message and speaks it`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)

        viewModel.loadByTagContent("   ")

        val state = viewModel.uiState.value
        assertEquals(ReadTaggedMedicine.EMPTY_TAG_MESSAGE, state.error)
        assertNull(state.medicineName)
        assertEquals(ReadTaggedMedicine.EMPTY_TAG_MESSAGE, voice.spoken.single())
        assertEquals(0, repository.resolveCalls)
    }

    @Test
    fun `replay re-speaks same announcement without resolving again`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)
        viewModel.loadByTagContent(NfcMedicinePayload(name = "布洛芬", expiryDate = "2099-01").encode())
        val first = voice.spoken.single()

        viewModel.replaySpeech()

        assertEquals(2, voice.spoken.size)
        assertEquals(first, voice.spoken.last())
        assertEquals("再听一遍不重新解析标签", 0, repository.resolveCalls)
    }

    @Test
    fun `replay before any announcement does nothing`() {
        val viewModel = createViewModel()

        viewModel.replaySpeech()

        assertTrue(voice.spoken.isEmpty())
    }

    @Test
    fun `stopSpeech stops tts and clears announcing`() {
        val viewModel = createViewModel()
        viewModel.loadByTagContent(NfcMedicinePayload(name = "布洛芬", expiryDate = "2099-01").encode())
        val stopCallsBefore = voice.stopCalls

        viewModel.stopSpeech()

        assertEquals(stopCallsBefore + 1, voice.stopCalls)
        assertFalse(viewModel.uiState.value.announcing)
    }

    @Test
    fun `instruction is prefetched and can be opened and retried`() {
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

    @Test
    fun `qa can be opened and asked after tag load`() = kotlinx.coroutines.runBlocking {
        val qaRepository = object : MedicineQaRepository {
            override suspend fun answer(
                question: String,
                context: MedicineQaContext,
                history: List<MedicineQaExchange>,
                onDelta: (String) -> Unit,
            ): String {
                onDelta("每天一次")
                return "每天一次"
            }
        }
        val viewModel = createViewModel(qaRepository = qaRepository)
        viewModel.loadByTagContent(NfcMedicinePayload(name = "布洛芬", expiryDate = "2099-01").encode())

        viewModel.openQa()
        assertTrue(viewModel.uiState.value.showQa)
        assertTrue(viewModel.uiState.value.qa.enabled)

        viewModel.askQaQuestion("怎么吃？")

        assertTrue(viewModel.uiState.value.qa.messages.any { it.fromUser && it.text == "怎么吃？" })
        assertTrue(viewModel.uiState.value.qa.messages.any { !it.fromUser && it.text == "每天一次" })
        assertFalse(viewModel.uiState.value.qa.thinking)
    }

    private fun createViewModel(
        repository: MedicineRepository = FakeRepository(),
        drugInfo: DrugInfoRepository = object : DrugInfoRepository {
            override suspend fun lookup(name: String?, code: String?): DrugInstruction? = null
        },
        qaRepository: MedicineQaRepository = object : MedicineQaRepository {
            override suspend fun answer(
                question: String,
                context: MedicineQaContext,
                history: List<MedicineQaExchange>,
                onDelta: (String) -> Unit,
            ): String = error("本测试不涉及问答")
        },
    ) = RecognitionViewModel(
        readTaggedMedicine = ReadTaggedMedicine(repository),
        buildAnnouncement = BuildMedicineAnnouncement(),
        lookupDrugInstruction = LookupDrugInstruction(drugInfo),
        askMedicineQuestion = AskMedicineQuestion(qaRepository),
        speechInput = object : SpeechInput {
            override fun start(
                onPartial: (String) -> Unit,
                onResult: (String) -> Unit,
                onError: (String) -> Unit,
            ) = Unit

            override fun stop() = Unit
        },
        streamingTts = object : StreamingSpeechSynthesizer {
            override fun start(onDone: () -> Unit, onError: (String) -> Unit) = Unit
            override fun append(text: String) = Unit
            override fun finish() = Unit
            override fun cancel() = Unit
        },
        voiceGuide = voice,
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

    private class ControllableVoiceGuide(private val autoFinish: Boolean) : VoiceGuide {
        val spoken = mutableListOf<String>()
        private val pendingDone = mutableListOf<() -> Unit>()
        var stopCalls = 0

        override fun speak(text: String, interrupt: Boolean, onDone: (() -> Unit)?) {
            spoken += text
            if (onDone == null) return
            if (autoFinish) onDone() else pendingDone.add(onDone)
        }

        fun finishLast() {
            pendingDone.removeLastOrNull()?.invoke()
        }

        override fun stop() {
            stopCalls += 1
        }
    }
}
