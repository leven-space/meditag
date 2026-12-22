package com.meditag.presentation

import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.RealtimeGuidanceEngine
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.LookupDrugByCode
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import com.meditag.presentation.speech.GuidanceSpeech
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
 * 录入页视频引导状态机守门测试（纯 JVM）：
 * 1. 返回主页时清理等待写标签状态（防 NFC 误写）；
 * 2. 视频引导阶段推进：正面停 3s → 慢转 7s（中段提醒一次）→ 背面停 3s → 自动收尾；
 * 3. 质量提示：停稳阶段问题播报防打扰，旋转阶段忽略晃动且不语音打断；
 * 4. 收尾抽帧回调：空帧/失败提示重录、有帧自动识别、失败保留帧供重试；
 * 5. 重录/取消/重听/相机权限与异常兜底。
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
        viewModel.onNameChange("布洛芬")
        viewModel.confirmAndSave()
        viewModel.startTagWrite()
        check(viewModel.uiState.value.awaitingTagWrite) { "前置条件：应进入等待写标签状态" }

        viewModel.cancelTagWrite()

        assertFalse("返回主页后不得继续等待写标签", viewModel.uiState.value.awaitingTagWrite)
        assertFalse("返回主页后不得处于绑定中", viewModel.uiState.value.bindingTag)
        assertNull("返回主页后应清除写标签提示", viewModel.uiState.value.tagWriteMessage)
        assertNull("返回主页后应清除写标签错误", viewModel.uiState.value.tagWriteError)
    }

    @Test
    fun `startCapture enters front hold video mode and speaks guidance`() {
        val viewModel = createViewModel()

        viewModel.startCapture()

        val state = viewModel.uiState.value
        assertTrue(state.captureMode)
        assertTrue(state.videoRecording)
        assertEquals(VideoPhase.HOLD_FRONT, state.videoPhase)
        assertEquals(1, state.videoAttempt)
        assertEquals(VideoCapturePlan.HOLD_FRONT_MS, state.phaseRemainingMs)
        assertNull("准备阶段不显示 3 秒倒计时", state.holdCountdownSeconds)
        assertEquals(GuidanceSpeech.VIDEO_INTRO, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_INTRO, voice.spoken.last())
        assertEquals("把药盒正面的药名，放进框里", state.frameHint)
        assertNotNull("启动后应挂载实时引导状态", state.realtime)
    }

    @Test
    fun `video ticks keep fallback phase countdown but no mechanical voice prompts`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        val spokenAtStart = voice.spoken.size

        viewModel.onVideoTick(3_999)
        assertEquals(VideoPhase.HOLD_FRONT, viewModel.uiState.value.videoPhase)
        assertNull("正面准备阶段不显示倒计时", viewModel.uiState.value.holdCountdownSeconds)

        viewModel.onVideoTick(4_000)
        assertEquals("正面最后 3 秒开始倒计时", 3, viewModel.uiState.value.holdCountdownSeconds)
        viewModel.onVideoTick(6_999)
        assertEquals(1, viewModel.uiState.value.holdCountdownSeconds)

        viewModel.onVideoTick(7_000)
        var state = viewModel.uiState.value
        assertEquals(VideoPhase.ROTATE, state.videoPhase)
        // 引导不再随固定阶段机械切换：未识别到字段前始终是「找药名」
        assertEquals("把药盒正面的药名，放进框里", state.frameHint)
        assertEquals(FrameTone.NEUTRAL, state.frameTone)
        assertNull(state.holdCountdownSeconds)

        viewModel.onVideoTick(VideoCapturePlan.ROTATE_MIDPOINT_MS)
        viewModel.onVideoTick(VideoCapturePlan.ROTATE_MIDPOINT_MS + 500)
        assertEquals("已移除旋转中段机械播报", 0, voice.spoken.count { it == GuidanceSpeech.VIDEO_ROTATE_HALFWAY })

        viewModel.onVideoTick(16_000)
        state = viewModel.uiState.value
        assertEquals(VideoPhase.HOLD_BACK, state.videoPhase)
        assertEquals("把药盒正面的药名，放进框里", state.frameHint)
        assertNull("背面翻面准备阶段不显示倒计时", state.holdCountdownSeconds)
        viewModel.onVideoTick(19_000)
        assertEquals(3, viewModel.uiState.value.holdCountdownSeconds)

        viewModel.onVideoTick(VideoCapturePlan.TOTAL_MS)
        state = viewModel.uiState.value
        assertTrue("22 秒固定时间线结束后仍等待实时识别/手动完成，不强制收尾", state.videoRecording)
        assertEquals(VideoPhase.HOLD_BACK, state.videoPhase)

        viewModel.onVideoTick(RealtimeGuidanceEngine.SESSION_LIMIT_MS)
        state = viewModel.uiState.value
        assertFalse("30 秒会话硬上限自动请求收尾", state.videoRecording)
        assertEquals(VideoPhase.FINISHING, state.videoPhase)
        assertEquals(GuidanceSpeech.VIDEO_FINISHED, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_FINISHED, voice.spoken.last())
        assertEquals("除开始与结束外不插入机械阶段语音", spokenAtStart + 1, voice.spoken.size)
    }

    @Test
    fun `bad frame during hold shows hint and speaks only once after it settles`() {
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
    fun `movement during rotate is expected and never interrupts with voice`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.onVideoTick(8_000)
        val moving = good.copy(stability = 0.1f)

        viewModel.onFrameSample(moving)
        viewModel.onFrameSample(moving)

        val state = viewModel.uiState.value
        // 旋转阶段忽略晃动提示，引导仍由实时识别目标决定（此时尚未识别到药名）
        assertEquals("把药盒正面的药名，放进框里", state.frameHint)
        assertEquals(FrameTone.NEUTRAL, state.frameTone)
        assertFalse("旋转阶段不得语音报晃动打断老人", voice.spoken.any { it.contains("晃") })
    }

    @Test
    fun `early finish stops recording and frames trigger recognition with labels`() {
        var received: List<MedicinePhoto> = emptyList()
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate {
                received = photos
                return MedicineCandidate(
                    name = "阿托伐他汀钙片",
                    nameConfidence = 0.9f,
                    expiryDate = "2027-03",
                    expiryDateConfidence = 0.9f,
                )
            }

            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository = aiRepository)
        viewModel.startCapture()
        viewModel.onVideoTick(8_000)

        viewModel.finishVideoCapture()
        assertFalse(viewModel.uiState.value.videoRecording)
        assertEquals(VideoPhase.FINISHING, viewModel.uiState.value.videoPhase)
        assertEquals(GuidanceSpeech.VIDEO_FINISHED, voice.spoken.last())

        val frames = listOf(
            EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 1_800L),
            EntryViewModel.CapturedPhoto(MedicineFace.BACK, byteArrayOf(2), label = "背面停留", capturedAtMs = 11_800L),
        )
        viewModel.onVideoFramesReady(frames)

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertEquals("阿托伐他汀钙片", state.name)
        assertEquals("2027-03", state.expiryDate)
        assertEquals("已分析 2 帧视频画面，请核对下面信息", state.recognitionHint)
        assertFalse(state.recognizing)
        assertTrue("识别成功后自动打开识别结果页", state.showRecognitionResult)
        assertFalse("识别结果页内嵌说明书要点，不再叠独立说明书面板", state.showInstruction)
        assertTrue(state.capturedPhotos.isEmpty())
        assertEquals(2, state.recognitionPhotos.size)
        assertEquals(listOf("正面停留", "背面停留"), received.map { it.label })
        assertEquals(listOf(1_800L, 11_800L), received.map { it.capturedAtMs })
    }

    @Test
    fun `recognition result page can be closed and stops voice guidance`() {
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                MedicineCandidate(
                    name = "阿托伐他汀钙片",
                    nameConfidence = 0.9f,
                    expiryDate = "2027-03",
                    expiryDateConfidence = 0.9f,
                )

            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository = aiRepository)
        viewModel.startCapture()
        val frames = listOf(
            EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 6_200L),
            EntryViewModel.CapturedPhoto(MedicineFace.BACK, byteArrayOf(2), label = "背面停留", capturedAtMs = 21_200L),
        )
        viewModel.onVideoFramesReady(frames)
        check(viewModel.uiState.value.showRecognitionResult)

        viewModel.closeRecognitionResult()

        assertFalse(viewModel.uiState.value.showRecognitionResult)
        assertEquals("关闭结果页应停止残留语音", 1, voice.stopCalls)
    }

    @Test
    fun `no result page opens when recognition finds no name or dates`() {
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                MedicineCandidate(traceCode = "6901234567890", traceCodeConfidence = 1f)

            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository = aiRepository)
        viewModel.startCapture()

        viewModel.onVideoFramesReady(
            listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 6_200L)),
        )

        val state = viewModel.uiState.value
        assertFalse("没有药名/日期时不进结果页", state.showRecognitionResult)
        assertEquals("画面里没查出药名，请手动填写或重新录制", state.recognitionHint)
    }

    @Test
    fun `empty video frames exit capture with readable error`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.finishVideoCapture()

        viewModel.onVideoFramesReady(emptyList())

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertFalse(state.videoRecording)
        assertEquals(VideoPhase.HOLD_FRONT, state.videoPhase)
        assertTrue(state.error.orEmpty().contains("重新录"))
        assertEquals(GuidanceSpeech.VIDEO_EMPTY, voice.spoken.last())
    }

    @Test
    fun `recognition failure keeps captured frames for retry`() {
        val viewModel = createViewModel(
            aiRepository = object : AiRecognitionRepository {
                override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                    throw AiRecognitionException("识别服务暂不可用，请手动填写")

                override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
            },
        )
        viewModel.startCapture()
        val frames = listOf(
            EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 1_800L),
            EntryViewModel.CapturedPhoto(MedicineFace.BACK, byteArrayOf(2), label = "背面停留", capturedAtMs = 11_800L),
        )

        viewModel.onVideoFramesReady(frames)

        val state = viewModel.uiState.value
        assertFalse(state.recognizing)
        assertEquals("识别服务暂不可用，请手动填写", state.error)
        assertEquals("识别失败时保留已采集画面，方便重试", 2, state.capturedPhotos.size)
    }

    @Test
    fun `restartVideoCapture resets phases and increments attempt for new recording`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.onVideoTick(8_000)
        val firstAttempt = viewModel.uiState.value.videoAttempt

        viewModel.restartVideoCapture()

        val state = viewModel.uiState.value
        assertTrue(state.captureMode)
        assertTrue(state.videoRecording)
        assertEquals(VideoPhase.HOLD_FRONT, state.videoPhase)
        assertEquals(firstAttempt + 1, state.videoAttempt)
        assertEquals(GuidanceSpeech.VIDEO_INTRO, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_INTRO, voice.spoken.last())
        assertEquals(0f, state.phaseProgress, 0.001f)
    }

    @Test
    fun `cancelCapture exits recording and stops voice`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.onVideoTick(8_000)

        viewModel.cancelCapture()

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertFalse(state.videoRecording)
        assertTrue(state.capturedPhotos.isEmpty())
        assertEquals(1, voice.stopCalls)
    }

    @Test
    fun `replayGuidance repeats current guidance without network`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.onVideoTick(7_000)
        val firstCount = voice.spoken.size

        viewModel.replayGuidance()

        assertEquals(firstCount + 1, voice.spoken.size)
        // 机械阶段播报已移除，重听重播当前引导（开始引导语或实时目标提示）
        assertEquals(viewModel.uiState.value.guidance, voice.spoken.last())
    }

    @Test
    fun `camera permission denial surfaces a readable error and exits capture`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.onCameraPermissionDenied()

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertFalse(state.videoRecording)
        assertTrue(state.error?.contains("相机权限") == true)
        assertNotNull(state.error)
        assertTrue(voice.spoken.last().contains("相机权限"))
    }

    @Test
    fun `video capture failure exits capture with readable error`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.onVideoCaptureFailed()

        val state = viewModel.uiState.value
        assertFalse(state.captureMode)
        assertFalse(state.videoRecording)
        assertEquals("录像失败，请重试", state.error)
        assertEquals("录像失败，请重试", voice.spoken.last())
    }

    @Test
    fun `empty-frame exit discards code evidence so re-recorded medicine is not contaminated`() {
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                MedicineCandidate(name = "新药", nameConfidence = 0.9f)

            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository)

        // 第一次录制：静默读到一个追溯码，但抽帧为空（如对着空桌面），未进入识别。
        viewModel.startCapture()
        viewModel.onCodeEvidenceCaptured(
            BarcodeResult(text = "TRACEOLD0000000001", format = "CODE_128", kind = BarcodeKind.TRACE_CODE),
            byteArrayOf(9),
        )
        assertEquals(1, viewModel.uiState.value.codeEvidencePhotos.size)
        viewModel.finishVideoCapture()
        viewModel.onVideoFramesReady(emptyList())
        assertTrue("空帧退出必须清掉静默码证据照片", viewModel.uiState.value.codeEvidencePhotos.isEmpty())

        // 老人原地重录另一盒药并成功识别：旧追溯码不得合并进新候选，旧 CODE 照片不得随新档案落盘。
        viewModel.startCapture()
        viewModel.onVideoFramesReady(
            listOf(
                EntryViewModel.CapturedPhoto(
                    MedicineFace.FRONT,
                    byteArrayOf(1),
                    label = "正面",
                    capturedAtMs = 1_000L,
                ),
            ),
        )

        val state = viewModel.uiState.value
        assertTrue("有药名应进入结果页", state.showRecognitionResult)
        assertEquals("新药", state.name)
        assertNull("旧追溯码不得污染新药候选", state.aiCandidate?.traceCode)
        assertTrue("不应残留码字段冲突", state.codeConflicts.isEmpty())
        assertEquals("仅 1 张视频帧落盘，无旧 CODE 证据帧", 1, state.recognitionPhotos.size)
        assertTrue(state.recognitionPhotos.none { it.face == MedicineFace.CODE })
    }

    @Test
    fun `video capture failure discards collected code evidence before retry`() {
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                MedicineCandidate(name = "新药", nameConfidence = 0.9f)

            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository)
        viewModel.startCapture()
        viewModel.onCodeEvidenceCaptured(
            BarcodeResult(text = "TRACEFAIL0000000001", kind = BarcodeKind.TRACE_CODE),
            byteArrayOf(9),
        )
        assertEquals(1, viewModel.uiState.value.codeEvidencePhotos.size)

        viewModel.onVideoCaptureFailed()

        assertTrue("录像失败必须清掉码证据照片", viewModel.uiState.value.codeEvidencePhotos.isEmpty())

        // 失败后原地重录成功：内部 codeEvidences 也必须已清空（行为上体现为不合并旧码、不落旧照片）。
        viewModel.startCapture()
        viewModel.onVideoFramesReady(
            listOf(
                EntryViewModel.CapturedPhoto(
                    MedicineFace.FRONT,
                    byteArrayOf(1),
                    label = "正面",
                    capturedAtMs = 1_000L,
                ),
            ),
        )

        val state = viewModel.uiState.value
        assertTrue(state.showRecognitionResult)
        assertNull("失败前读到的追溯码不得合并进重录的新药", state.aiCandidate?.traceCode)
        assertEquals(1, state.recognitionPhotos.size)
    }

    @Test
    fun `no frames recognition attempt surfaces error instead of calling cloud`() {
        val viewModel = createViewModel()

        viewModel.recognizeCaptured()

        assertEquals("请先录制药盒视频或选择照片", viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.recognizing)
    }

    private fun createViewModel(
        aiRepository: AiRecognitionRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate = error("不应触发")
            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        },
    ): EntryViewModel {
        val fakeMedicineRepository = EmptyMedicineRepository()
        return EntryViewModel(
            registerMedicine = RegisterMedicine(fakeMedicineRepository),
            bindTag = BindTag(fakeMedicineRepository),
            recognizeMedicine = RecognizeMedicine(aiRepository),
            lookupDrugByCode = LookupDrugByCode(EmptyDrugInfoRepository()),
            lookupDrugInstruction = LookupDrugInstruction(EmptyDrugInfoRepository()),
            medicineRepository = fakeMedicineRepository,
            voiceGuide = voice,
        )
    }

    /** 状态机测试不关心说明书查询：默认「查不到」，不影响候选预填断言。 */
    private class EmptyDrugInfoRepository : DrugInfoRepository {
        override suspend fun lookup(name: String?, code: String?): DrugInstruction? = null
    }

    private class EmptyMedicineRepository : MedicineRepository {
        private val drug = Drug(id = "drug-fixed", name = "布洛芬")
        private var pack = Pack(id = "pack-fixed", drugId = drug.id)

        override suspend fun loadLibrary(): MedicineLibrary = MedicineLibrary(drugs = listOf(drug), packs = listOf(pack))

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack {
            pack = pack.copy(productionDate = input.productionDate, expiryDate = input.expiryDate, traceCode = input.traceCode)
            return RegisteredPack(drug, pack)
        }

        override suspend fun setBoardCount(packId: String, count: Int): Pack {
            pack = pack.copy(boards = (1..count).map { Board(id = "board-$it", index = it) })
            return pack
        }

        override suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
            pack = pack.copy(boards = pack.boards.map { if (it.id == boardId) it.copy(nfcUid = uid) else it })
            return pack
        }

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = null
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
