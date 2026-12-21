package com.meditag.presentation

import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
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
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineQaRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.LookupDrugByCode
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import com.meditag.presentation.speech.GuidanceSpeech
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
    private lateinit var speech: FakeSpeechInput
    private lateinit var tts: FakeStreamingTts
    private lateinit var qa: FakeQaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        voice = FakeVoiceGuide()
        speech = FakeSpeechInput()
        tts = FakeStreamingTts()
        qa = FakeQaRepository()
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
        assertEquals("请把药盒正面朝上，放进框里", state.frameHint)
    }

    @Test
    fun `video ticks advance phases with voice prompts and midpoint cue once`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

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
        assertEquals(GuidanceSpeech.VIDEO_ROTATE, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_ROTATE, voice.spoken.last())
        assertEquals("慢慢向右转一圈", state.frameHint)
        assertEquals(FrameTone.GOOD, state.frameTone)
        assertNull(state.holdCountdownSeconds)

        viewModel.onVideoTick(VideoCapturePlan.ROTATE_MIDPOINT_MS)
        assertEquals(1, voice.spoken.count { it == GuidanceSpeech.VIDEO_ROTATE_HALFWAY })
        viewModel.onVideoTick(VideoCapturePlan.ROTATE_MIDPOINT_MS + 500)
        assertEquals("中段提醒只播一次", 1, voice.spoken.count { it == GuidanceSpeech.VIDEO_ROTATE_HALFWAY })

        viewModel.onVideoTick(16_000)
        state = viewModel.uiState.value
        assertEquals(VideoPhase.HOLD_BACK, state.videoPhase)
        assertEquals(GuidanceSpeech.VIDEO_BACK_HOLD, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_BACK_HOLD, voice.spoken.last())
        assertEquals("请把药盒背面朝上，停 3 秒", state.frameHint)
        assertNull("背面翻面准备阶段不显示倒计时", state.holdCountdownSeconds)
        viewModel.onVideoTick(19_000)
        assertEquals(3, viewModel.uiState.value.holdCountdownSeconds)

        viewModel.onVideoTick(VideoCapturePlan.TOTAL_MS)
        state = viewModel.uiState.value
        assertFalse("22 秒到时自动请求收尾", state.videoRecording)
        assertEquals(VideoPhase.FINISHING, state.videoPhase)
        assertEquals(GuidanceSpeech.VIDEO_FINISHED, state.guidance)
        assertEquals(GuidanceSpeech.VIDEO_FINISHED, voice.spoken.last())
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
        assertEquals("慢慢向右转一圈", state.frameHint)
        assertEquals(FrameTone.GOOD, state.frameTone)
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
        assertTrue(
            "进入结果页自动播报关键信息摘要",
            voice.spoken.any { it.contains("识别完成") && it.contains("阿托伐他汀钙片") && it.contains("2027 年 3 月") },
        )
    }

    @Test
    fun `recognition result page can be closed and summary replayed`() {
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

        viewModel.replayRecognitionSummary()
        assertEquals(
            "识别完成。根据视频 2 个关键帧，药名：阿托伐他汀钙片，有效期到 2027 年 3 月。请核对关键信息。",
            voice.spoken.last(),
        )

        viewModel.closeRecognitionResult()

        assertFalse(viewModel.uiState.value.showRecognitionResult)
        assertEquals("关闭结果页应停止播报", 1, voice.stopCalls)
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
        assertEquals(GuidanceSpeech.CANDIDATE_NONE, voice.spoken.last())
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
        assertTrue(voice.spoken.any { it.contains("识别服务暂不可用") })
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
        assertEquals(GuidanceSpeech.VIDEO_ROTATE, voice.spoken.last())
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
    fun `no frames recognition attempt surfaces error instead of calling cloud`() {
        val viewModel = createViewModel()

        viewModel.recognizeCaptured()

        assertEquals("请先录制药盒视频或选择照片", viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.recognizing)
    }

    @Test
    fun `voice question transcribes partials then streams answer to tts with context and history`() {
        val viewModel = createResultViewModel()
        qa.responder = { _, _, _, onDelta ->
            onDelta("每天一次，")
            onDelta("每次一片。")
            "每天一次，每次一片。"
        }

        val spokenBaseline = voice.spoken.size
        viewModel.startQaListening()
        var state = viewModel.uiState.value
        assertTrue(state.qaListening)
        assertEquals(1, speech.startCalls)
        assertNull(state.qaError)

        speech.onPartial?.invoke("这个药")
        assertEquals("这个药", viewModel.uiState.value.qaPartial)
        speech.onPartial?.invoke("这个药怎么吃")
        assertEquals("这个药怎么吃", viewModel.uiState.value.qaPartial)

        speech.onResult?.invoke("这个药怎么吃？")
        state = viewModel.uiState.value
        assertFalse(state.qaListening)
        assertFalse(state.qaThinking)
        assertEquals("最终转写后清空实时预览", "", state.qaPartial)
        assertTrue("回答流式播报中", state.qaSpeaking)
        assertEquals(
            listOf(
                EntryViewModel.QaMessage(fromUser = true, text = "这个药怎么吃？"),
                EntryViewModel.QaMessage(fromUser = false, text = "每天一次，每次一片。"),
            ),
            state.qaMessages,
        )
        assertEquals("这个药怎么吃？", qa.lastQuestion)
        assertEquals("阿托伐他汀钙片", qa.lastContext?.name)
        assertEquals("2027-03", qa.lastContext?.expiryDate)
        assertTrue("结果页问答应知道识别来自视频关键帧", qa.lastContext?.fromVideo == true)
        assertEquals(1, tts.startCalls)
        assertEquals(listOf("每天一次，每次一片。"), tts.appended)
        assertEquals(1, tts.finishCalls)
        assertEquals("回答走流式 TTS，不再走系统 TTS", spokenBaseline, voice.spoken.size)

        tts.onDone?.invoke()
        assertFalse("播放完成后收起播报状态", viewModel.uiState.value.qaSpeaking)

        qa.responder = { _, _, _, onDelta ->
            onDelta("对本品过敏者禁用。")
            "对本品过敏者禁用。"
        }
        viewModel.askQaQuestion("有什么禁忌？")

        assertEquals(
            listOf(MedicineQaExchange("这个药怎么吃？", "每天一次，每次一片。")),
            qa.lastHistory,
        )
        assertEquals(4, viewModel.uiState.value.qaMessages.size)
        assertEquals(listOf("每天一次，每次一片。", "对本品过敏者禁用。"), tts.appended)
    }

    @Test
    fun `answer bubble updates incrementally while model streams`() {
        val viewModel = createResultViewModel()
        val snapshots = mutableListOf<List<EntryViewModel.QaMessage>>()
        qa.responder = { _, _, _, onDelta ->
            onDelta("每天一次，")
            snapshots += viewModel.uiState.value.qaMessages
            onDelta("每次一片。")
            "每天一次，每次一片。"
        }

        viewModel.askQaQuestion("怎么吃？")

        assertEquals("每天一次，", snapshots.single().last().text)
        assertEquals("每天一次，每次一片。", viewModel.uiState.value.qaMessages.last().text)
    }

    @Test
    fun `tts failure mid stream falls back to system voice guide with full answer`() {
        val viewModel = createResultViewModel()
        qa.responder = { _, _, _, onDelta ->
            tts.onError?.invoke("语音播报失败")
            onDelta("每天一次，每次一片。")
            "每天一次，每次一片。"
        }

        viewModel.askQaQuestion("怎么吃？")

        val state = viewModel.uiState.value
        assertFalse(state.qaSpeaking)
        assertNull("TTS 降级不显示错误横幅，文字回答不受影响", state.qaError)
        assertEquals("每天一次，每次一片。", state.qaMessages.last().text)
        assertEquals("每天一次，每次一片。", voice.spoken.last())
        assertEquals(0, tts.finishCalls)
    }

    @Test
    fun `tts failure after stream finished speaks full answer via system voice guide`() {
        val viewModel = createResultViewModel()
        qa.responder = { _, _, _, onDelta ->
            onDelta("每天一次，每次一片。")
            "每天一次，每次一片。"
        }

        viewModel.askQaQuestion("怎么吃？")
        assertTrue(viewModel.uiState.value.qaSpeaking)
        assertEquals(1, tts.finishCalls)

        tts.onError?.invoke("语音播报失败")

        assertFalse(viewModel.uiState.value.qaSpeaking)
        assertEquals("每天一次，每次一片。", voice.spoken.last())
    }

    @Test
    fun `speech error surfaces readable hint and speaks it`() {
        val viewModel = createResultViewModel()
        viewModel.startQaListening()

        speech.onError?.invoke("没听清，请再说一遍")

        val state = viewModel.uiState.value
        assertFalse(state.qaListening)
        assertEquals("没听清，请再说一遍", state.qaError)
        assertEquals("没听清，请再说一遍", voice.spoken.last())
        assertEquals(0, qa.calls)
    }

    @Test
    fun `blank speech result asks user to repeat without calling model`() {
        val viewModel = createResultViewModel()
        viewModel.startQaListening()

        speech.onResult?.invoke("   ")

        val state = viewModel.uiState.value
        assertFalse(state.qaListening)
        assertEquals("没听清，请再说一遍", state.qaError)
        assertTrue(state.qaMessages.isEmpty())
        assertEquals(0, qa.calls)
    }

    @Test
    fun `qa failure surfaces readable error and speaks it`() {
        val viewModel = createResultViewModel()
        qa.responder = { _, _, _, _ -> throw AiRecognitionException("AI 密钥无效，请到设置里检查") }

        viewModel.askQaQuestion("这个药过期了吗？")

        val state = viewModel.uiState.value
        assertFalse(state.qaThinking)
        assertFalse(state.qaSpeaking)
        assertEquals("AI 密钥无效，请到设置里检查", state.qaError)
        assertEquals(1, state.qaMessages.size)
        assertTrue(state.qaMessages.single().fromUser)
        assertEquals("AI 密钥无效，请到设置里检查", voice.spoken.last())
        assertTrue("失败时取消流式 TTS", tts.cancelCalls >= 2)
    }

    @Test
    fun `mic permission denial surfaces readable hint`() {
        val viewModel = createResultViewModel()

        viewModel.onQaMicPermissionDenied()

        val state = viewModel.uiState.value
        assertFalse(state.qaListening)
        assertTrue(state.qaError.orEmpty().contains("麦克风权限"))
        assertEquals(state.qaError, voice.spoken.last())
    }

    @Test
    fun `stopQaListening cancels recognition and close stops all qa work`() {
        val viewModel = createResultViewModel()
        val baselineStops = speech.stopCalls
        viewModel.startQaListening()
        viewModel.stopQaListening()
        assertFalse(viewModel.uiState.value.qaListening)
        assertEquals(baselineStops + 1, speech.stopCalls)
        assertNull("取消后旧识别结果不得再回调", speech.onResult)

        viewModel.startQaListening()
        viewModel.closeRecognitionResult()

        assertFalse(viewModel.uiState.value.showRecognitionResult)
        assertFalse(viewModel.uiState.value.qaListening)
        assertTrue(viewModel.uiState.value.qaMessages.isEmpty())
        assertNull(speech.onResult)
    }

    @Test
    fun `qa is ignored outside result page`() {
        val viewModel = createViewModel()

        viewModel.askQaQuestion("这个药怎么吃？")

        assertEquals(0, qa.calls)
        assertTrue(viewModel.uiState.value.qaMessages.isEmpty())
    }

    private fun createResultViewModel(
        candidate: MedicineCandidate = MedicineCandidate(
            name = "阿托伐他汀钙片",
            nameConfidence = 0.9f,
            expiryDate = "2027-03",
            expiryDateConfidence = 0.9f,
        ),
    ): EntryViewModel {
        val aiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate = candidate
            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        val viewModel = createViewModel(aiRepository)
        viewModel.startCapture()
        viewModel.onVideoFramesReady(
            listOf(
                EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 6_200L),
                EntryViewModel.CapturedPhoto(MedicineFace.BACK, byteArrayOf(2), label = "背面停留", capturedAtMs = 21_200L),
            ),
        )
        check(viewModel.uiState.value.showRecognitionResult) { "前置条件：应打开识别结果页" }
        return viewModel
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
            askMedicineQuestion = AskMedicineQuestion(qa),
            speechInput = speech,
            streamingTts = tts,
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

    private class FakeSpeechInput : SpeechInput {
        var onPartial: ((String) -> Unit)? = null
        var onResult: ((String) -> Unit)? = null
        var onError: ((String) -> Unit)? = null
        var startCalls = 0
        var stopCalls = 0

        override fun start(
            onPartial: (String) -> Unit,
            onResult: (String) -> Unit,
            onError: (String) -> Unit,
        ) {
            startCalls += 1
            this.onPartial = onPartial
            this.onResult = onResult
            this.onError = onError
        }

        override fun stop() {
            stopCalls += 1
            onPartial = null
            onResult = null
            onError = null
        }
    }

    private class FakeStreamingTts : StreamingSpeechSynthesizer {
        var onDone: (() -> Unit)? = null
        var onError: ((String) -> Unit)? = null
        val appended = mutableListOf<String>()
        var startCalls = 0
        var finishCalls = 0
        var cancelCalls = 0

        override fun start(onDone: () -> Unit, onError: (String) -> Unit) {
            startCalls += 1
            this.onDone = onDone
            this.onError = onError
        }

        override fun append(text: String) {
            appended += text
        }

        override fun finish() {
            finishCalls += 1
        }

        override fun cancel() {
            cancelCalls += 1
            onDone = null
            onError = null
        }
    }

    private class FakeQaRepository : MedicineQaRepository {
        var responder: suspend (
            String,
            MedicineQaContext,
            List<MedicineQaExchange>,
            (String) -> Unit,
        ) -> String = { _, _, _, _ -> "默认回答" }
        var calls = 0
        var lastQuestion: String? = null
        var lastContext: MedicineQaContext? = null
        var lastHistory: List<MedicineQaExchange> = emptyList()

        override suspend fun answer(
            question: String,
            context: MedicineQaContext,
            history: List<MedicineQaExchange>,
            onDelta: (String) -> Unit,
        ): String {
            calls += 1
            lastQuestion = question
            lastContext = context
            lastHistory = history
            return responder(question, context, history, onDelta)
        }
    }
}
