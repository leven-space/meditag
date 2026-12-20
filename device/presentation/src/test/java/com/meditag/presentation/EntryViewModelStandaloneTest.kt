package com.meditag.presentation

import com.meditag.domain.capture.FrameSample
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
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
 * 2. 自包含标签载荷：入库后生成，未入库为 null；
 * 3. 标签写入结果：失败原因透传、成功绑定本地档案并提示成功；
 * 4. 照片识别把带面标识的 [MedicinePhoto] 交给仓储。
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
        val ai = FakeAiRepository(onCode = { error("空码不应调用识别仓储") })
        val viewModel = createViewModel(ai = ai)

        viewModel.recognizeByCode("   ")

        val state = viewModel.uiState.value
        assertEquals("请输入包装上的条码或追溯码", state.error)
        assertFalse(state.recognizing)
    }

    @Test
    fun `recognizeByCode prefills candidate and speaks confirmation`() {
        val ai = FakeAiRepository(
            onCode = { code ->
                assertEquals("6901234567890", code)
                MedicineCandidate(
                    name = "布洛芬缓释胶囊",
                    nameConfidence = 0.92f,
                    expiryDate = "2027-03",
                    expiryDateConfidence = 0.86f,
                    traceCode = "6901234567890",
                    traceCodeConfidence = 1f,
                )
            },
        )
        val viewModel = createViewModel(ai = ai)

        viewModel.recognizeByCode(" 6901234567890 ")

        val state = viewModel.uiState.value
        assertFalse(state.recognizing)
        assertEquals("布洛芬缓释胶囊", state.name)
        assertTrue(state.nameFromAi)
        assertEquals("2027-03", state.expiryDate)
        assertEquals("已根据条码给出候选，请核对下面信息", state.recognitionHint)
        assertTrue(voice.spoken.any { it.contains("信息已经填好") })
    }

    @Test
    fun `recognizeByCode drops low confidence fields before prefilling`() {
        val ai = FakeAiRepository(
            onCode = {
                MedicineCandidate(
                    name = "可能是布洛芬",
                    nameConfidence = 0.3f,
                    expiryDate = "2027-03",
                    expiryDateConfidence = 0.9f,
                )
            },
        )
        val viewModel = createViewModel(ai = ai)

        viewModel.recognizeByCode("6901234567890")

        val state = viewModel.uiState.value
        assertEquals("", state.name)
        assertFalse(state.nameFromAi)
        assertEquals("2027-03", state.expiryDate)
    }

    @Test
    fun `recognizeByCode failure surfaces readable reason and keeps manual editing possible`() {
        val ai = FakeAiRepository(onCode = { throw AiRecognitionException("AI 密钥无效，请到设置里检查") })
        val viewModel = createViewModel(ai = ai)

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
        val ai = FakeAiRepository(
            onImage = {
                MedicineCandidate(
                    name = "阿托伐他汀钙片",
                    nameConfidence = 0.95f,
                    productionDate = "2025-03",
                    productionDateConfidence = 0.9f,
                    expiryDate = "2027-03",
                    expiryDateConfidence = 0.9f,
                    traceCode = "6901234567890",
                    traceCodeConfidence = 1f,
                )
            },
        )
        val viewModel = createViewModel(ai = ai, medicineRepo = medicineRepo)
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

        val saved = viewModel.uiState.value.savedMedicine
        assertNotNull("确认入库后应生成本地保存结果", saved)
        assertEquals("pack-fixed", viewModel.uiState.value.savedPackId)
        val payload = NfcMedicinePayload.decode(viewModel.buildTagPayload())
        assertEquals("阿托伐他汀钙片", payload?.name)
        assertEquals("2025-03", payload?.productionDate)
        assertEquals("2027-03", payload?.expiryDate)
        assertEquals("6901234567890", payload?.traceCode)
    }

    @Test
    fun `onTagWritten failure surfaces writer reason from main activity`() {
        val viewModel = createViewModel()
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
        viewModel.startTagWrite()

        viewModel.onTagWritten(tagUid = "04A1B2C3", written = false)

        assertEquals("标签写入失败，请换个标签或重试", viewModel.uiState.value.tagWriteError)
    }

    @Test
    fun `onTagWritten success binds tag uid to saved pack and reports success`() {
        val medicineRepo = FakeMedicineRepository()
        val viewModel = createViewModel(medicineRepo = medicineRepo)
        viewModel.applyCandidate(MedicineCandidate(name = "布洛芬", nameConfidence = 0.9f))
        viewModel.confirmAndSave()
        viewModel.startTagWrite()

        viewModel.onTagWritten(tagUid = "04A1B2C3", written = true)

        val state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertFalse(state.bindingTag)
        assertEquals("04A1B2C3" to "pack-fixed", medicineRepo.lastBind)
        assertEquals("标签写入成功，可以贴到药盒上了", state.tagWriteMessage)
        assertNull(state.tagWriteError)
    }

    @Test
    fun `recognizeCaptured forwards face labelled photos in capture order`() {
        var received: List<MedicinePhoto> = emptyList()
        val ai = FakeAiRepository(
            onImage = { photos ->
                received = photos
                MedicineCandidate(name = "阿莫西林胶囊", nameConfidence = 0.9f)
            },
        )
        val viewModel = createViewModel(ai = ai)
        viewModel.startCapture()
        capture(viewModel, fingerprint = 0x0F0F0F0F0F0F0F0FL)
        capture(viewModel, fingerprint = 0x3333333333333333L)

        repeat(4) { viewModel.skipCurrentFace() }

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), received.map { it.face })
        assertEquals("阿莫西林胶囊", viewModel.uiState.value.name)
    }

    private fun capture(viewModel: EntryViewModel, fingerprint: Long) {
        viewModel.onFrameSample(good)
        viewModel.onFrameSample(good)
        viewModel.onFrameSample(good)
        val request = requireNotNull(viewModel.uiState.value.captureRequest) { "三帧达标后应产生拍照请求" }
        viewModel.onPhotoCaptured(request.id, byteArrayOf(fingerprint.toByte()), fingerprint)
    }

    private fun createViewModel(
        ai: AiRecognitionRepository = FakeAiRepository(),
        medicineRepo: FakeMedicineRepository = FakeMedicineRepository(),
    ): EntryViewModel = EntryViewModel(
        registerMedicine = RegisterMedicine(medicineRepo),
        bindTag = BindTag(medicineRepo),
        recognizeMedicine = RecognizeMedicine(ai),
        voiceGuide = voice,
    )

    private class FakeAiRepository(
        private val onImage: suspend (List<MedicinePhoto>) -> MedicineCandidate = { error("不应触发") },
        private val onCode: suspend (String) -> MedicineCandidate = { error("不应触发") },
    ) : AiRecognitionRepository {
        override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate = onImage(photos)
        override suspend fun recognizeByCode(code: String): MedicineCandidate = onCode(code)
    }

    private class FakeMedicineRepository : MedicineRepository {
        var lastBind: Pair<String, String>? = null

        override suspend fun resolveByTagUid(uid: String): Medicine? = null

        override suspend fun register(medicine: Medicine): RegisteredMedicine =
            RegisteredMedicine(medicine.copy(id = "medicine-fixed"), packId = "pack-fixed")

        override suspend fun bindTag(uid: String, packId: String) {
            lastBind = uid to packId
        }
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
