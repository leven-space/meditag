package com.meditag.presentation

import com.meditag.domain.capture.FrameSample
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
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
 * 录入页状态机守门测试（纯 JVM）：
 * 1. 返回主页时清理等待写标签状态（防 NFC 误写）；
 * 2. 实时取景自动拍照：连续达标触发、坏帧提示与语音防打扰、面推进、重拍/跳过/取消；
 * 3. 重复拍照拦截：过像面暂停、可「仍然拍」覆盖、可「翻到下一面」跳过；
 * 4. 六面处理完自动开始识别，成功/失败有语音反馈。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryViewModelTest {

    private val good = FrameSample(
        brightness = 0.5f,
        sharpness = 0.2f,
        detail = 0.3f,
        stability = 0.95f,
        textCoverage = 0.1f,
    )

    private lateinit var voice: FakeVoiceGuide

    private val distinctFingerprints = longArrayOf(
        0x0F0F0F0F0F0F0F0FL,
        0x3333333333333333L,
        0x5555555555555555L,
        -0x5555555555555555L,
        -0x3333333333333333L,
        -0x0F0F0F0F0F0F0F0FL,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        voice = FakeVoiceGuide()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `cancelTagWrite clears awaiting state so returning home cannot miswrite a tag`() {
        val viewModel = createViewModel()
        viewModel.startTagWrite()
        check(viewModel.uiState.value.awaitingTagWrite) { "前置条件：应进入等待写标签状态" }

        viewModel.cancelTagWrite()

        assertFalse("返回主页后不得继续等待写标签", viewModel.uiState.value.awaitingTagWrite)
        assertFalse("返回主页后不得处于绑定中", viewModel.uiState.value.bindingTag)
        assertNull("返回主页后应清除写标签提示", viewModel.uiState.value.tagWriteMessage)
        assertNull("返回主页后应清除写标签错误", viewModel.uiState.value.tagWriteError)
    }

    @Test
    fun `startCapture enters front face and speaks guidance`() {
        val viewModel = createViewModel()

        viewModel.startCapture()

        val state = viewModel.uiState.value
        assertTrue(state.captureMode)
        assertEquals(MedicineFace.FRONT, state.currentFace)
        assertEquals(1, state.currentFaceNumber)
        assertTrue(state.guidance.orEmpty().contains("正面"))
        assertEquals(state.guidance, voice.spoken.last())
        assertNull(state.captureRequest)
    }

    @Test
    fun `three good frames trigger auto capture request`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.onFrameSample(good)
        viewModel.onFrameSample(good)
        assertNull("前两帧只累计稳定，不发起拍照", viewModel.uiState.value.captureRequest)

        viewModel.onFrameSample(good)

        val state = viewModel.uiState.value
        assertTrue("第三帧达标应进入拍照中", state.capturing)
        assertEquals("正在拍照…", state.frameHint)
        assertEquals(FrameTone.GOOD, state.frameTone)
        assertEquals(MedicineFace.FRONT, state.captureRequest?.face)
        assertFalse("自动拍照不跳过重复检测", state.captureRequest?.allowDuplicate ?: true)
    }

    @Test
    fun `bad frame shows hint and speaks only once after it settles`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        val dark = good.copy(brightness = 0.05f)

        viewModel.onFrameSample(dark)
        assertTrue(viewModel.uiState.value.frameHint.orEmpty().contains("暗"))
        assertEquals(FrameTone.WARN, viewModel.uiState.value.frameTone)
        assertFalse("单帧抖动不打断语音", voice.spoken.any { it.contains("暗") })

        viewModel.onFrameSample(dark)
        viewModel.onFrameSample(dark)
        assertEquals(1, voice.spoken.count { it.contains("暗") })

        val blurry = good.copy(sharpness = 0.001f)
        viewModel.onFrameSample(blurry)
        viewModel.onFrameSample(blurry)
        assertTrue(viewModel.uiState.value.frameHint.orEmpty().contains("糊"))
        assertEquals(1, voice.spoken.count { it.contains("糊") })
    }

    @Test
    fun `captured photo advances to back face and speaks next prompt`() {
        val viewModel = createViewModel()
        val request = triggerCapture(viewModel)

        viewModel.onPhotoCaptured(request.id, byteArrayOf(1, 2, 3), fingerprint = 100L)

        val state = viewModel.uiState.value
        assertEquals(1, state.capturedFaces.size)
        assertEquals(MedicineFace.FRONT, state.capturedFaces.first().face)
        assertEquals(MedicineFace.BACK, state.currentFace)
        assertFalse(state.capturing)
        assertNull(state.captureRequest)
        assertTrue(state.guidance.orEmpty().contains("背面"))
        assertEquals(state.guidance, voice.spoken.last())
        assertEquals("请把药盒的背面放进框里", state.frameHint)
    }

    @Test
    fun `duplicate photo pauses and can be overridden`() {
        val viewModel = createViewModel()
        val first = triggerCapture(viewModel)
        viewModel.onPhotoCaptured(first.id, byteArrayOf(1), fingerprint = 100L)

        val second = triggerCapture(viewModel, face = MedicineFace.BACK)
        viewModel.onPhotoCaptured(second.id, byteArrayOf(2), fingerprint = 100L)

        val dupState = viewModel.uiState.value
        assertEquals(1, dupState.capturedFaces.size)
        assertEquals(MedicineFace.BACK, dupState.currentFace)
        assertEquals(MedicineFace.BACK, dupState.duplicate?.current)
        assertEquals(MedicineFace.FRONT, dupState.duplicate?.matches)
        assertTrue(dupState.guidance.orEmpty().contains("很像"))
        assertEquals(dupState.guidance, voice.spoken.last())
        assertFalse("重复时不得继续自动拍照", dupState.capturing)

        viewModel.captureDespiteDuplicate()
        val override = viewModel.uiState.value
        assertNull(override.duplicate)
        assertTrue(override.captureRequest?.allowDuplicate == true)
        assertEquals(MedicineFace.BACK, override.captureRequest?.face)

        viewModel.onPhotoCaptured(override.captureRequest!!.id, byteArrayOf(2), fingerprint = 100L)
        val done = viewModel.uiState.value
        assertEquals("确认仍然拍后应收下这一面", 2, done.capturedFaces.size)
        assertEquals(MedicineFace.LEFT, done.currentFace)
    }

    @Test
    fun `skipping duplicate advances without saving the face`() {
        val viewModel = createViewModel()
        val first = triggerCapture(viewModel)
        viewModel.onPhotoCaptured(first.id, byteArrayOf(1), fingerprint = 100L)
        val second = triggerCapture(viewModel, face = MedicineFace.BACK)
        viewModel.onPhotoCaptured(second.id, byteArrayOf(2), fingerprint = 100L)

        viewModel.skipDuplicateFace()

        val state = viewModel.uiState.value
        assertEquals(1, state.capturedFaces.size)
        assertNull(state.duplicate)
        assertEquals(MedicineFace.LEFT, state.currentFace)
    }

    @Test
    fun `manual capture bypasses quality but requests current face`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.requestManualCapture()

        val state = viewModel.uiState.value
        assertTrue(state.capturing)
        assertEquals(MedicineFace.FRONT, state.captureRequest?.face)
        assertFalse(state.captureRequest?.allowDuplicate ?: true)
    }

    @Test
    fun `stale photo callback is ignored`() {
        val viewModel = createViewModel()
        val request = triggerCapture(viewModel)

        viewModel.onPhotoCaptured(request.id + 99, byteArrayOf(1), fingerprint = 100L)

        assertEquals(0, viewModel.uiState.value.capturedFaces.size)
        assertTrue(viewModel.uiState.value.capturing)
    }

    @Test
    fun `empty photo reports readable error and stays on face`() {
        val viewModel = createViewModel()
        val request = triggerCapture(viewModel)

        viewModel.onPhotoCaptured(request.id, ByteArray(0), fingerprint = 0L)

        val state = viewModel.uiState.value
        assertEquals(0, state.capturedFaces.size)
        assertEquals(MedicineFace.FRONT, state.currentFace)
        assertFalse(state.capturing)
        assertTrue(state.frameHint.orEmpty().contains("重拍"))
        assertEquals(state.guidance, voice.spoken.last())
    }

    @Test
    fun `skipping all six faces exits capture and asks for at least one photo`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        repeat(MedicineFace.entries.size) { viewModel.skipCurrentFace() }

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertEquals("请至少拍 1 面照片", state.error)
        assertTrue(state.capturedFaces.isEmpty())
    }

    @Test
    fun `six faces auto start recognition then voice confirms candidate`() {
        val viewModel = createViewModel(
            aiRepository = object : AiRecognitionRepository {
                override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                    MedicineCandidate(
                        name = "阿托伐他汀钙片",
                        nameConfidence = 0.9f,
                        expiryDate = "2027-03",
                        expiryDateConfidence = 0.9f,
                    )

                override suspend fun recognizeByCode(code: String): MedicineCandidate =
                    error("不应触发")
            },
        )
        viewModel.startCapture()
        repeat(MedicineFace.entries.size) { index ->
            val request = triggerCapture(viewModel)
            viewModel.onPhotoCaptured(
                request.id,
                byteArrayOf(index.toByte()),
                fingerprint = distinctFingerprints[index],
            )
        }

        val state = viewModel.uiState.value
        assertFalse("拍满六面后退出取景", state.captureMode)
        assertEquals("阿托伐他汀钙片", state.name)
        assertEquals("2027-03", state.expiryDate)
        assertEquals("已分析 6 张照片，请核对下面信息", state.recognitionHint)
        assertFalse(state.recognizing)
        assertTrue(state.capturedFaces.isEmpty())
        assertTrue(voice.spoken.any { it.contains("信息已经填好") })
    }

    @Test
    fun `recognition failure keeps photos and speaks retry guidance`() {
        val viewModel = createViewModel(
            aiRepository = object : AiRecognitionRepository {
                override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                    throw AiRecognitionException("识别服务暂不可用，请手动填写")

                override suspend fun recognizeByCode(code: String): MedicineCandidate =
                    error("不应触发")
            },
        )
        val request = triggerCapture(viewModel)
        viewModel.onPhotoCaptured(request.id, byteArrayOf(1), fingerprint = distinctFingerprints[0])
        val second = triggerCapture(viewModel, face = MedicineFace.BACK)
        viewModel.onPhotoCaptured(second.id, byteArrayOf(2), fingerprint = distinctFingerprints[1])
        // 跳过后四面，触发自动识别
        repeat(4) { viewModel.skipCurrentFace() }

        val state = viewModel.uiState.value
        assertFalse(state.recognizing)
        assertEquals("识别服务暂不可用，请手动填写", state.error)
        assertEquals("识别失败时保留已拍照片，方便重试", 2, state.capturedFaces.size)
        assertTrue(voice.spoken.any { it.contains("识别服务暂不可用") })
    }

    @Test
    fun `clearCapturedImages resets faces and face index while staying in capture mode`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        val request = triggerCapture(viewModel)
        viewModel.onPhotoCaptured(request.id, byteArrayOf(1), fingerprint = 10L)

        viewModel.clearCapturedImages()

        val state = viewModel.uiState.value
        assertTrue(state.captureMode)
        assertEquals(0, state.capturedFaces.size)
        assertEquals(MedicineFace.FRONT, state.currentFace)
        assertTrue(state.guidance.orEmpty().contains("正面"))
    }

    @Test
    fun `cancelCapture exits capture mode and stops voice`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        val request = triggerCapture(viewModel)
        viewModel.onPhotoCaptured(request.id, byteArrayOf(1), fingerprint = 1L)

        viewModel.cancelCapture()

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertEquals(0, state.capturedFaces.size)
        assertEquals(1, voice.stopCalls)
    }

    @Test
    fun `replayGuidance repeats current guidance without network`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        val firstCount = voice.spoken.size

        viewModel.replayGuidance()

        assertEquals(firstCount + 1, voice.spoken.size)
        assertEquals(viewModel.uiState.value.guidance, voice.spoken.last())
    }

    @Test
    fun `camera permission denial surfaces a readable error and exits capture`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.onCameraPermissionDenied()

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertTrue(state.error?.contains("相机权限") == true)
        assertNotNull(state.error)
        assertTrue(voice.spoken.last().contains("相机权限"))
    }

    @Test
    fun `no photo recognition attempt surfaces error instead of calling cloud`() {
        val viewModel = createViewModel()

        viewModel.recognizeCaptured()

        assertEquals("请先拍至少 1 面照片", viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.recognizing)
    }

    /** 连续喂三帧达标样本拿到自动拍照请求。 */
    private fun triggerCapture(
        viewModel: EntryViewModel,
        face: MedicineFace = viewModel.uiState.value.currentFace,
    ): EntryViewModel.CaptureRequest {
        if (!viewModel.uiState.value.captureMode) viewModel.startCapture()
        if (viewModel.uiState.value.currentFace != face) {
            error("当前面 ${viewModel.uiState.value.currentFace} 与期望 $face 不一致")
        }
        viewModel.onFrameSample(good)
        viewModel.onFrameSample(good)
        viewModel.onFrameSample(good)
        return requireNotNull(viewModel.uiState.value.captureRequest) { "三帧达标后应产生拍照请求" }
    }

    private fun createViewModel(
        aiRepository: AiRecognitionRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate = error("不应触发")
            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        },
    ): EntryViewModel {
        val fakeMedicineRepository = object : MedicineRepository {
            override suspend fun resolveByTagUid(uid: String): Medicine? = null
            override suspend fun register(medicine: Medicine): RegisteredMedicine = error("不应触发")
            override suspend fun bindTag(uid: String, packId: String) = error("不应触发")
        }
        return EntryViewModel(
            registerMedicine = RegisterMedicine(fakeMedicineRepository),
            bindTag = BindTag(fakeMedicineRepository),
            recognizeMedicine = RecognizeMedicine(aiRepository),
            voiceGuide = voice,
        )
    }

    private class FakeVoiceGuide : VoiceGuide {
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
