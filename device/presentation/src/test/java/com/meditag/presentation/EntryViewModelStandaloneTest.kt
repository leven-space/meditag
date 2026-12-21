package com.meditag.presentation

import com.meditag.domain.capture.FrameSample
import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.DrugMatcher
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineQaRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.LookupDrugByCode
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 单机模式录入页守门测试（纯 JVM）：
 * 1. 条码识别：空码不发请求、成功预填候选、失败给可读原因；
 * 2. 新版自包含标签载荷：入库后生成，含板号；未入库为 null；
 * 3. 一药多板：写标签前填板数（默认 1）生成槽位、连续写多板自动推进、可暂停续写；
 * 4. 标签写入结果：失败原因透传、成功绑定到当前药板；
 * 5. 查重只对相同追溯码提示；照片识别把带面标识的 [MedicinePhoto] 交给仓储。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryViewModelStandaloneTest {

    private val good = FrameSample(
        brightness = 0.5f,
        sharpness = 0.2f,
        detail = 0.3f,
        stability = 0.95f,
        textCoverage = 0.1f,
    )

    private lateinit var voice: RecordingVoiceGuide

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        voice = RecordingVoiceGuide()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `recognizeByCode with blank input reports readable error and never calls repository`() {
        val viewModel = createViewModel(drugInfo = FakeDrugInfoRepository(failOnCall = true))

        viewModel.recognizeByCode("   ")

        val state = viewModel.uiState.value
        assertEquals("请输入包装上的条码或追溯码", state.error)
        assertFalse(state.recognizing)
    }

    @Test
    fun `recognizeByCode prefills name and GS1 date and opens instruction panel`() {
        val drugInfo = FakeDrugInfoRepository(
            DrugInstruction(name = "布洛芬缓释胶囊", confidence = 0.92f, precautions = "饭后服用"),
        )
        val viewModel = createViewModel(drugInfo = drugInfo)

        viewModel.recognizeByCode(" (01)06901234567892(17)270301 ")

        val state = viewModel.uiState.value
        assertFalse(state.recognizing)
        assertEquals("布洛芬缓释胶囊", state.name)
        assertTrue(state.nameFromAi)
        assertEquals("2027-03", state.expiryDate)
        assertEquals("(01)06901234567892(17)270301", state.scannedCode)
        assertEquals("已根据条码给出候选，请核对下面信息", state.recognitionHint)
        assertTrue(voice.spoken.any { it.contains("信息已经填好") })
        assertEquals("饭后服用", state.instruction?.precautions)
        assertTrue(state.showInstruction)
    }

    @Test
    fun `recognizeByCode drops low confidence name and never claims fields are filled`() {
        val drugInfo = FakeDrugInfoRepository(DrugInstruction(name = "可能是布洛芬", confidence = 0.3f))
        val viewModel = createViewModel(drugInfo = drugInfo)

        viewModel.recognizeByCode("(01)06901234567892(17)270301")

        val state = viewModel.uiState.value
        assertEquals("", state.name)
        assertFalse(state.nameFromAi)
        assertEquals("2027-03", state.expiryDate)
        assertTrue(state.recognitionHint?.contains("药名") == true)
        assertFalse(voice.spoken.any { it.contains("信息已经填好") })
        // 低置信度的猜测药名连说明书面板都不展示，避免把猜的药名当说明书给老人看
        assertNull(state.instruction)
        assertFalse(state.showInstruction)
    }

    @Test
    fun `recognizeByCode with plain code keeps manually typed fields`() {
        val viewModel = createViewModel(drugInfo = FakeDrugInfoRepository())
        viewModel.onNameChange("我自己填的药名")
        viewModel.onExpiryDateChange("2028-01")

        viewModel.recognizeByCode("6901234567890")

        val state = viewModel.uiState.value
        assertEquals("我自己填的药名", state.name)
        assertEquals("2028-01", state.expiryDate)
        assertFalse(voice.spoken.any { it.contains("信息已经填好") })
        assertTrue(state.recognitionHint?.contains("没查出药名") == true)
        assertEquals("6901234567890", state.aiCandidate?.traceCode)
    }

    @Test
    fun `recognizeByCode failure surfaces readable reason and keeps manual editing possible`() {
        val drugInfo = FakeDrugInfoRepository(
            failure = AiRecognitionException("AI 密钥无效，请到设置里检查"),
        )
        val viewModel = createViewModel(drugInfo = drugInfo)

        viewModel.recognizeByCode("6901234567890")

        val state = viewModel.uiState.value
        assertFalse(state.recognizing)
        assertEquals("AI 密钥无效，请到设置里检查", state.error)
        assertTrue(voice.spoken.contains("AI 密钥无效，请到设置里检查"))
    }

    @Test
    fun `buildTagPayload is null before medicine is confirmed`() {
        val viewModel = createViewModel()

        assertNull(viewModel.buildTagPayload())
    }

    @Test
    fun `buildTagPayload encodes self contained payload after confirm save`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.applyCandidate(
            MedicineCandidate(
                name = "阿托伐他汀钙片",
                nameConfidence = 0.95f,
                productionDate = "2025-03",
                productionDateConfidence = 0.9f,
                expiryDate = "2027-03",
                expiryDateConfidence = 0.9f,
                traceCode = "6901234567890",
                traceCodeConfidence = 1f,
            ),
        )

        viewModel.confirmAndSave()

        val saved = viewModel.uiState.value.savedPack
        assertNotNull("确认入库后应生成本地保存结果", saved)
        assertEquals("pack-fixed", saved?.id)
        assertEquals("阿托伐他汀钙片", viewModel.uiState.value.savedDrug?.name)
        val payload = viewModel.buildTagPayload()
        assertEquals("阿托伐他汀钙片", payload?.name)
        assertEquals("2025-03", payload?.productionDate)
        assertEquals("2027-03", payload?.expiryDate)
        assertEquals("6901234567890", payload?.traceCode)
        assertNull("未生成药板槽位时不带板号", payload?.boardLabel)
    }

    @Test
    fun `default board count is one and can be adjusted before writing`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()

        assertEquals(1, viewModel.uiState.value.boardCount)

        viewModel.adjustBoardCount(2)
        assertEquals(3, viewModel.uiState.value.boardCount)

        viewModel.startTagWrite()
        val state = viewModel.uiState.value
        assertEquals("按填写板数生成 3 个药板槽位", 3, state.savedPack?.boards?.size)
        assertEquals("1/3", viewModel.buildTagPayload()?.boardLabel)
        assertTrue(state.awaitingTagWrite)
        assertEquals(1, state.savedPack?.boards?.first()?.index)
    }

    @Test
    fun `continuous tag writing advances to next board and completes when all bound`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()
        viewModel.adjustBoardCount(2)
        viewModel.startTagWrite()

        viewModel.onTagWritten(tagUid = "UID-1", written = true)
        var state = viewModel.uiState.value
        assertTrue("写完第 1 板自动等待下一板", state.awaitingTagWrite)
        assertEquals(2, state.savedPack?.boards?.first { it.id == state.writingBoardId }?.index)
        assertTrue(state.tagWriteMessage.orEmpty().contains("第 1 板写入成功"))
        assertTrue(state.tagWriteMessage.orEmpty().contains("第 2 板"))
        assertEquals("2/3", viewModel.buildTagPayload()?.boardLabel)

        viewModel.onTagWritten(tagUid = "UID-2", written = true)
        state = viewModel.uiState.value
        assertTrue(state.awaitingTagWrite)
        assertEquals(3, state.savedPack?.boards?.first { it.id == state.writingBoardId }?.index)

        viewModel.onTagWritten(tagUid = "UID-3", written = true)
        state = viewModel.uiState.value
        assertFalse("全部写完后停止等待", state.awaitingTagWrite)
        assertFalse(state.bindingTag)
        assertNull(state.writingBoardId)
        assertEquals("全部 3 板标签写入成功，可以贴到药板上了", state.tagWriteMessage)
        assertEquals(3, state.savedPack?.boundBoardCount)
        assertEquals(
            listOf("UID-1", "UID-2", "UID-3"),
            state.savedPack?.boards?.map { it.nfcUid },
        )
    }

    @Test
    fun `pause tag write keeps progress and start resumes from next unbound board`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()
        viewModel.adjustBoardCount(2)
        viewModel.startTagWrite()
        viewModel.onTagWritten(tagUid = "UID-1", written = true)

        viewModel.pauseTagWrite()

        var state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertEquals("已写 1/3 板，可稍后在药箱里继续补写", state.tagWriteMessage)
        assertEquals(1, state.savedPack?.boundBoardCount)

        viewModel.startTagWrite()
        state = viewModel.uiState.value
        assertTrue(state.awaitingTagWrite)
        assertEquals(2, state.savedPack?.boards?.first { it.id == state.writingBoardId }?.index)
        assertEquals("2/3", viewModel.buildTagPayload()?.boardLabel)
    }

    @Test
    fun `clearing a prefilled date is not restored from candidate on save`() {
        val viewModel = createViewModel()
        viewModel.applyCandidate(
            MedicineCandidate(
                name = "布洛芬",
                nameConfidence = 0.9f,
                expiryDate = "2027-03",
                expiryDateConfidence = 1f,
            ),
        )
        viewModel.onExpiryDateChange("")

        viewModel.confirmAndSave()

        assertNull(viewModel.uiState.value.savedPack?.expiryDate)
    }

    @Test
    fun `onTagWritten failure surfaces writer reason from main activity`() {
        val viewModel = createViewModel()
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()
        viewModel.startTagWrite()

        viewModel.onTagWritten(
            tagUid = "04A1B2C3",
            written = false,
            failureReason = "标签容量不够，请换大容量标签（NTAG215/216）",
        )

        val state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertEquals("标签容量不够，请换大容量标签（NTAG215/216）", state.tagWriteError)
    }

    @Test
    fun `onTagWritten failure without reason falls back to generic hint`() {
        val viewModel = createViewModel()
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()
        viewModel.startTagWrite()

        viewModel.onTagWritten(tagUid = "04A1B2C3", written = false)

        assertEquals("标签写入失败，请换个标签或重试", viewModel.uiState.value.tagWriteError)
    }

    @Test
    fun `onTagWritten success binds tag uid to current board and reports success`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.applyCandidate(MedicineCandidate(name = "布洛芬", nameConfidence = 0.9f))
        viewModel.confirmAndSave()
        viewModel.startTagWrite()

        viewModel.onTagWritten(tagUid = "04A1B2C3", written = true)

        val state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertFalse(state.bindingTag)
        assertEquals("04A1B2C3", state.savedPack?.boards?.single()?.nfcUid)
        assertEquals("pack-fixed", medicineRepo.lastBind?.first)
        assertEquals("04A1B2C3", medicineRepo.lastBind?.third)
        assertEquals("全部 1 板标签写入成功，可以贴到药板上了", state.tagWriteMessage)
        assertNull(state.tagWriteError)
    }

    @Test
    fun `video frames keep labels and timestamps when forwarded to AI`() {
        var received: List<MedicinePhoto> = emptyList()
        val ai = FakeAiRepository(
            onImage = { photos ->
                received = photos
                MedicineCandidate(name = "阿莫西林胶囊", nameConfidence = 0.9f)
            },
        )
        val viewModel = createViewModel(ai = ai)
        viewModel.startCapture()

        viewModel.onVideoFramesReady(
            listOf(
                EntryViewModel.CapturedPhoto(
                    face = MedicineFace.FRONT,
                    bytes = byteArrayOf(1),
                    label = "正面停留",
                    capturedAtMs = 1_800L,
                ),
                EntryViewModel.CapturedPhoto(
                    face = MedicineFace.BACK,
                    bytes = byteArrayOf(2),
                    label = "背面停留",
                    capturedAtMs = 11_800L,
                ),
            ),
        )

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), received.map { it.face })
        assertEquals(listOf("正面停留", "背面停留"), received.map { it.label })
        assertEquals(listOf(1_800L, 11_800L), received.map { it.capturedAtMs })
        assertEquals("阿莫西林胶囊", viewModel.uiState.value.name)
        assertEquals("已分析 2 帧视频画面，请核对下面信息", viewModel.uiState.value.recognitionHint)
        assertTrue(viewModel.uiState.value.showRecognitionResult)
    }

    @Test
    fun `imported gallery photos go through image recognition and are attached on confirm save`() {
        var received: List<MedicinePhoto> = emptyList()
        val medicineRepo = FakeMedicineRepository()
        val ai = FakeAiRepository(onImage = { photos ->
            received = photos
            MedicineCandidate(name = "莲芝消炎滴丸", nameConfidence = 0.95f)
        })
        val viewModel = createViewModel(ai = ai, medicineRepo = medicineRepo)
        val faces = listOf(MedicineFace.FRONT, MedicineFace.BACK).mapIndexed { index, face ->
            EntryViewModel.CapturedPhoto(face, byteArrayOf(index.toByte()))
        }

        viewModel.onPhotosImported(faces)

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), received.map { it.face })
        assertEquals("莲芝消炎滴丸", viewModel.uiState.value.name)
        assertTrue(viewModel.uiState.value.capturedPhotos.isEmpty())
        assertEquals(2, viewModel.uiState.value.recognitionPhotos.size)
        assertTrue("识别成功后自动打开识别结果页", viewModel.uiState.value.showRecognitionResult)

        viewModel.confirmAndSave()

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), medicineRepo.lastPhotos.map { it.face })
        assertEquals(listOf(0, 1), medicineRepo.lastPhotos.map { it.bytes.first().toInt() })
        assertTrue(viewModel.uiState.value.recognitionPhotos.isEmpty())
        assertFalse("确认入库成功后关闭识别结果页", viewModel.uiState.value.showRecognitionResult)
    }

    @Test
    fun `confirm save without photo recognition sends no photos`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.applyCandidate(MedicineCandidate(name = "布洛芬", nameConfidence = 0.9f))

        viewModel.confirmAndSave()

        assertNotNull(viewModel.uiState.value.savedPack)
        assertTrue(medicineRepo.lastPhotos.isEmpty())
    }

    @Test
    fun `scanned trace code is kept for instruction retry with honest hint`() {
        val viewModel = createViewModel(drugInfo = FakeDrugInfoRepository())

        viewModel.onBarcodeScanned(BarcodeResult("81234567890123456789", "OCR_TRACE", BarcodeKind.TRACE_CODE))

        val state = viewModel.uiState.value
        assertEquals("81234567890123456789", state.scannedCode)
        assertTrue(state.recognitionHint?.contains("没查出药名") == true)
        assertEquals("说明书没查到，可点说明书重试", state.instructionError)
    }

    @Test
    fun `photo recognition opens result page with instruction loaded inline`() {
        val ai = FakeAiRepository(
            onImage = { MedicineCandidate(name = "阿莫西林胶囊", nameConfidence = 0.9f) },
        )
        val drugInfo = FakeDrugInfoRepository(
            DrugInstruction(name = "阿莫西林胶囊", confidence = 0.88f, precautions = "青霉素过敏者禁用"),
        )
        val viewModel = createViewModel(ai = ai, drugInfo = drugInfo)

        viewModel.onPhotosImported(
            listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1))),
        )

        val state = viewModel.uiState.value
        assertEquals("阿莫西林胶囊", state.name)
        assertEquals("青霉素过敏者禁用", state.instruction?.precautions)
        assertTrue("识别成功后自动打开识别结果页", state.showRecognitionResult)
        assertFalse("结果页内嵌说明书要点，不叠独立说明书面板", state.showInstruction)
        assertFalse(state.instructionLoading)
    }

    @Test
    fun `instruction lookup failure never blocks the prefilled form or result page`() {
        val ai = FakeAiRepository(
            onImage = { MedicineCandidate(name = "阿莫西林胶囊", nameConfidence = 0.9f) },
        )
        val drugInfo = FakeDrugInfoRepository(failure = AiRecognitionException("识别超时，请检查网络后重试"))
        val viewModel = createViewModel(ai = ai, drugInfo = drugInfo)
        viewModel.onPhotosImported(
            listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1))),
        )

        val state = viewModel.uiState.value
        assertEquals("阿莫西林胶囊", state.name)
        assertEquals("识别超时，请检查网络后重试", state.instructionError)
        assertTrue(state.showRecognitionResult)
        assertFalse(state.showInstruction)
        assertNull(state.error)
    }

    @Test
    fun `instruction panel can be closed and reopened from entry`() {
        val drugInfo = FakeDrugInfoRepository(
            DrugInstruction(name = "布洛芬缓释胶囊", confidence = 0.9f, precautions = "饭后服用"),
        )
        val viewModel = createViewModel(drugInfo = drugInfo)
        viewModel.recognizeByCode("6901234567890")
        viewModel.closeInstruction()

        assertFalse(viewModel.uiState.value.showInstruction)
        viewModel.openInstruction()
        assertTrue(viewModel.uiState.value.showInstruction)
    }

    @Test
    fun `failed gallery import reports readable error`() {
        val viewModel = createViewModel()

        viewModel.onPhotosImportFailed()

        assertEquals("相册照片读取失败，请换一张或改用录像", viewModel.uiState.value.error)
    }

    @Test
    fun `same trace code warns duplicate and force adds on second confirm`() {
        val repo = FakeMedicineRepository(
            existing = listOf(
                PackInput(name = "阿托伐他汀钙片", expiryDate = "2027-03", traceCode = "6901234567890"),
            ),
        )
        val viewModel = createViewModel(medicineRepo = repo)
        viewModel.applyCandidate(
            MedicineCandidate(name = "阿托伐他汀钙片", nameConfidence = 0.9f, traceCode = "6901234567890"),
        )

        viewModel.confirmAndSave()

        assertTrue(viewModel.uiState.value.duplicateWarning.orEmpty().contains("相同追溯码"))
        assertTrue(viewModel.uiState.value.duplicateWarning.orEmpty().contains("阿托伐他汀钙片"))
        assertNull(viewModel.uiState.value.savedPack)

        viewModel.confirmAndSave(forceDuplicate = true)

        assertNotNull(viewModel.uiState.value.savedPack)
        assertNull(viewModel.uiState.value.duplicateWarning)
    }

    @Test
    fun `same name and expiry without same trace code is allowed as another pack`() {
        val repo = FakeMedicineRepository(
            existing = listOf(PackInput(name = "阿托伐他汀钙片", expiryDate = "2027-03")),
        )
        val viewModel = createViewModel(medicineRepo = repo)
        viewModel.onNameChange("阿托伐他汀钙片")
        viewModel.onExpiryDateChange("2027-03")

        viewModel.confirmAndSave()

        assertNull(viewModel.uiState.value.duplicateWarning)
        assertNotNull(viewModel.uiState.value.savedPack)
    }

    private fun createViewModel(
        ai: AiRecognitionRepository = FakeAiRepository(),
        medicineRepo: FakeMedicineRepository = FakeMedicineRepository(),
        drugInfo: DrugInfoRepository = FakeDrugInfoRepository(),
    ): EntryViewModel = EntryViewModel(
        registerMedicine = RegisterMedicine(medicineRepo),
        bindTag = BindTag(medicineRepo),
        recognizeMedicine = RecognizeMedicine(ai),
        lookupDrugByCode = LookupDrugByCode(drugInfo),
        lookupDrugInstruction = LookupDrugInstruction(drugInfo),
        medicineRepository = medicineRepo,
        askMedicineQuestion = AskMedicineQuestion(
            object : MedicineQaRepository {
                override suspend fun answer(
                    question: String,
                    context: MedicineQaContext,
                    history: List<MedicineQaExchange>,
                    onDelta: (String) -> Unit,
                ): String = error("本测试不涉及问答")
            },
        ),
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

    private class FakeDrugInfoRepository(
        private val result: DrugInstruction? = null,
        private val failure: Throwable? = null,
        private val failOnCall: Boolean = false,
    ) : DrugInfoRepository {
        override suspend fun lookup(name: String?, code: String?): DrugInstruction? {
            if (failOnCall) error("空码不应发起说明书查询")
            if (failure != null) throw failure
            return result
        }
    }

    private class FakeAiRepository(
        private val onImage: suspend (List<MedicinePhoto>) -> MedicineCandidate = { error("不应触发") },
        private val onCode: suspend (String) -> MedicineCandidate = { error("不应触发") },
    ) : AiRecognitionRepository {
        override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate = onImage(photos)
        override suspend fun recognizeByCode(code: String): MedicineCandidate = onCode(code)
    }

    private class FakeMedicineRepository(
        existing: List<PackInput> = emptyList(),
    ) : MedicineRepository {
        val drugs = mutableListOf<Drug>()
        val packs = mutableListOf<Pack>()
        var lastPhotos: List<MedicinePhoto> = emptyList()
        var lastBind: Triple<String, String, String>? = null

        init {
            existing.forEach { input ->
                val drug = drugs.firstOrNull { DrugMatcher.sameGroup(it, input.name, input.spec, input.producer) }
                    ?: Drug(id = "drug-existing-${drugs.size + 1}", name = input.name, spec = input.spec, producer = input.producer)
                        .also { drugs += it }
                packs += Pack(
                    id = "pack-existing-${packs.size + 1}",
                    drugId = drug.id,
                    productionDate = input.productionDate,
                    expiryDate = input.expiryDate,
                    traceCode = input.traceCode,
                )
            }
        }

        override suspend fun loadLibrary(): MedicineLibrary = MedicineLibrary(drugs.toList(), packs.toList())

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack {
            lastPhotos = photos
            val drug = drugs.firstOrNull { DrugMatcher.sameGroup(it, input.name, input.spec, input.producer) }
                ?: Drug(id = "drug-fixed", name = input.name, spec = input.spec, producer = input.producer)
                    .also { drugs += it }
            val pack = Pack(
                id = "pack-fixed",
                drugId = drug.id,
                productionDate = input.productionDate,
                expiryDate = input.expiryDate,
                traceCode = input.traceCode,
                source = input.source,
            )
            packs += pack
            return RegisteredPack(drug, pack)
        }

        override suspend fun setBoardCount(packId: String, count: Int): Pack {
            val existing = packs.first { it.id == packId }
            val oldById = existing.boards.associateBy { it.id }
            val kept = existing.boards.filter { it.index <= count }.toMutableList()
            val existingIndexes = kept.map { it.index }.toSet()
            for (index in 1..count) {
                if (index !in existingIndexes) {
                    kept += Board(id = "board-$index", index = index)
                }
            }
            val updated = existing.copy(boards = kept.sortedBy { it.index })
            packs.replaceAll { if (it.id == packId) updated else it }
            check(oldById.isNotEmpty() || updated.boards.isNotEmpty())
            return updated
        }

        override suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
            lastBind = Triple(packId, boardId, uid)
            val existing = packs.first { it.id == packId }
            val updated = existing.copy(
                boards = existing.boards.map { board ->
                    when {
                        board.id == boardId -> board.copy(nfcUid = uid)
                        board.nfcUid.equals(uid, ignoreCase = true) -> board.copy(nfcUid = null)
                        else -> board
                    }
                },
            )
            packs.replaceAll { if (it.id == packId) updated else it }
            return updated
        }

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = null
    }

    private class RecordingVoiceGuide : VoiceGuide {
        val spoken = mutableListOf<String>()
        var stopCalls = 0

        override fun speak(text: String, interrupt: Boolean, onDone: (() -> Unit)?) {
            spoken += text
            onDone?.invoke()
        }

        override fun stop() {
            stopCalls += 1
        }
    }
}
