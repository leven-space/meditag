package com.meditag.presentation

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.ReadTaggedMedicine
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
 * 1. 自包含 NFC 载荷直接还原药品并自动播报（不查本地档案）；
 * 2. 历史 UID 走本地档案反查；空标签/未找到给出明确可听提示；
 * 3. 「再听一遍」重念同一句不重新解析；「正在朗读」状态随 TTS 回调收起。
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
    fun `self contained payload shows medicine status and announces automatically`() {
        val repository = FakeRepository()
        val viewModel = createViewModel(repository)
        val payload = NfcMedicinePayload(name = "阿托伐他汀钙片", expiryDate = "2099-12").encode()

        viewModel.loadByTagContent(payload)

        val state = viewModel.uiState.value
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals("阿托伐他汀钙片", state.medicineName)
        assertEquals("2099-12", state.expiryDate)
        assertEquals(ExpiryStatus.VALID, state.status)
        assertEquals("自包含载荷无需查本地档案", 0, repository.resolveCalls)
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
    fun `legacy uid falls back to local archive`() {
        val repository = FakeRepository(
            byUid = mapOf(
                "04A1B2C3" to Medicine(id = "m1", name = "阿莫西林胶囊", expiryDate = "2000-01", nfcUid = "04A1B2C3"),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.loadByTagContent(" 04A1B2C3 ")

        val state = viewModel.uiState.value
        assertEquals("阿莫西林胶囊", state.medicineName)
        assertEquals(ExpiryStatus.EXPIRED, state.status)
        assertEquals(1, repository.resolveCalls)
        assertTrue(voice.spoken.single().contains("已经过期"))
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
    fun `unknown legacy uid reports readable error and speaks it`() {
        val viewModel = createViewModel(FakeRepository())

        viewModel.loadByTagContent("DEADBEEF")

        val state = viewModel.uiState.value
        assertTrue(state.error.orEmpty().contains("未找到该标签绑定的药品"))
        assertTrue(voice.spoken.single().contains("未找到该标签绑定的药品"))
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

    private fun createViewModel(repository: MedicineRepository = FakeRepository()) = RecognitionViewModel(
        readTaggedMedicine = ReadTaggedMedicine(repository),
        buildAnnouncement = BuildMedicineAnnouncement(),
        voiceGuide = voice,
    )

    private class FakeRepository(
        private val byUid: Map<String, Medicine> = emptyMap(),
    ) : MedicineRepository {
        var resolveCalls = 0

        override suspend fun resolveByTagUid(uid: String): Medicine? {
            resolveCalls += 1
            return byUid[uid]
        }

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine = error("不应触发")

        override suspend fun bindTag(uid: String, packId: String) = error("不应触发")

        override suspend fun listMedicines(): List<Medicine> = error("不应触发")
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
