package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.capture.AutoCaptureJudge
import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.MedicineRepositoryException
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/** 取景框当前色调：NEUTRAL 等待，GOOD 达标，WARN 需调整或重复提醒。 */
enum class FrameTone { NEUTRAL, GOOD, WARN }

/**
 * 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。
 *
 * AI 识别流程：单个「AI 识别」入口 → 全屏相机引导录制药盒 360° 视频（正面 4 秒准备 + 3 秒停稳 →
 * 慢转 9 秒 → 背面 3 秒翻面 + 3 秒停稳，共 22 秒自动结束）→ 抽帧交给多模态模型一次识别 →
 * 自动打开「识别结果」页（关键信息加粗、AI 标注来源关键帧、语音播报）；相册照片走同一识别链路。
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
    private val bindTag: BindTag,
    private val recognizeMedicine: RecognizeMedicine,
    private val lookupDrugByCode: LookupDrugByCode,
    private val lookupDrugInstruction: LookupDrugInstruction,
    private val askMedicineQuestion: AskMedicineQuestion,
    private val speechInput: SpeechInput,
    private val streamingTts: StreamingSpeechSynthesizer,
    private val voiceGuide: VoiceGuide,
) : ViewModel() {

    /** 一张用于识别/入库的照片或视频抽帧：面标识 + JPEG + 可选视频帧标签/时间戳。 */
    data class CapturedPhoto(
        val face: MedicineFace,
        val bytes: ByteArray,
        val label: String? = null,
        val capturedAtMs: Long? = null,
    )

    /** 结果页语音问答的一条消息：fromUser=true 为用户提问，false 为助手回答。 */
    data class QaMessage(
        val fromUser: Boolean,
        val text: String,
    )

    data class UiState(
        val name: String = "",
        val nameFromAi: Boolean = false,
        /** 保留 AI 候选原值：确认入库时据此标记 source=ai_candidate，而不是写死 manual。 */
        val aiCandidate: MedicineCandidate? = null,
        val productionDate: String = "",
        val expiryDate: String = "",
        val saving: Boolean = false,
        /** AI 识别中：大按钮禁用并显示「正在识别，请稍候」。 */
        val recognizing: Boolean = false,
        /** 视频引导录制态：true 时展示全屏相机与录制悬浮层。 */
        val captureMode: Boolean = false,
        /** 取景器是否应处于录像中：false 且 captureMode=true 表示已请求收尾（正在停止录像/抽帧）。 */
        val videoRecording: Boolean = false,
        /** 当前视频引导阶段。 */
        val videoPhase: VideoPhase = VideoPhase.HOLD_FRONT,
        /** 每次开始/重录递增，驱动取景器重新开始一段录像。 */
        val videoAttempt: Int = 0,
        /** 当前阶段进度 0..1。 */
        val phaseProgress: Float = 0f,
        /** 当前阶段剩余毫秒（用于倒计时显示）。 */
        val phaseRemainingMs: Long = 0L,
        /** 待识别/重试的照片或视频抽帧（视频抽帧最多 6 帧）。 */
        val capturedPhotos: List<CapturedPhoto> = emptyList(),
        /** 最近一次用于识别的照片或视频抽帧：确认入库时随档案一起持久化，保存成功后释放内存。 */
        val recognitionPhotos: List<CapturedPhoto> = emptyList(),
        /** 当前步骤的语音/字幕引导文案（「重听」重播这一句）。 */
        val guidance: String? = null,
        /** 取景框实时提示（太暗/太糊/拿稳/很好）。 */
        val frameHint: String? = null,
        val frameTone: FrameTone = FrameTone.NEUTRAL,
        /** 识别完成后的大字提示（按实际填入字段给文案，绝不空字段报「已填好」）。 */
        val recognitionHint: String? = null,
        /** 视频/照片识别成功后自动打开「识别结果」全屏页（关键信息加粗 + AI 标注 + 语音播报）。 */
        val showRecognitionResult: Boolean = false,
        /** 结果页语音问答对话记录（问/答气泡）。 */
        val qaMessages: List<QaMessage> = emptyList(),
        /** 正在听用户说话（DashScope 流式 ASR 收音中）。 */
        val qaListening: Boolean = false,
        /** 语音提问实时转写预览（「您说：…」），识别完成/取消后清空。 */
        val qaPartial: String = "",
        /** 正在请求大模型回答（含流式增量生成中）。 */
        val qaThinking: Boolean = false,
        /** 正在流式播报回答（DashScope 流式 TTS 播放中）。 */
        val qaSpeaking: Boolean = false,
        /** 语音识别/问答失败提示（同时语音播报）。 */
        val qaError: String? = null,
        /** 最近一次扫码/手动输入的码，用于按码重查说明书。 */
        val scannedCode: String? = null,
        /** 实时查到的说明书要点；只展示，不写档案、不写 NFC 标签。 */
        val instruction: DrugInstruction? = null,
        val instructionLoading: Boolean = false,
        val instructionError: String? = null,
        /** 说明书全屏面板是否展开：识别成功后自动带上。 */
        val showInstruction: Boolean = false,
        val savedMedicine: Medicine? = null,
        val savedPackId: String? = null,
        /** 等待用户把标签靠近手机写入；为 true 时 NFC 事件走写标签分支。 */
        val awaitingTagWrite: Boolean = false,
        val bindingTag: Boolean = false,
        val tagWriteMessage: String? = null,
        val tagWriteError: String? = null,
        val error: String? = null,
    ) {
        /** 兼容上传与计数：只取各帧字节。 */
        val capturedImages: List<ByteArray> get() = capturedPhotos.map { it.bytes }

        /** 当前阶段剩余整秒（向上取整，至少 1 秒）。 */
        val phaseRemainingSeconds: Int get() = ((phaseRemainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)

        /** 停顿阶段最后 3 秒倒计时（3/2/1）；准备阶段、旋转或收尾返回 null。 */
        val holdCountdownSeconds: Int?
            get() = when (videoPhase) {
                VideoPhase.HOLD_FRONT, VideoPhase.HOLD_BACK ->
                    if (phaseRemainingMs <= VideoCapturePlan.HOLD_STOP_MS) {
                        ((phaseRemainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                    } else {
                        null
                    }
                else -> null
            }
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 只用于取景质量问题的实时提示（不再用于自动拍照）。 */
    private val judge = AutoCaptureJudge()

    /** 语音防打扰：同一问题连续出现 2 帧才播报一次，换问题/恢复正常后复位。 */
    private var spokenIssue: FrameIssue? = null
    private var pendingIssue: FrameIssue? = null
    private var pendingIssueSamples = 0

    /** 旋转阶段中段提醒只播一次。 */
    private var rotateMidpointSpoken = false

    /** 结果页问答请求任务：关闭结果页/重新录制/入库时取消，避免旧回答回写。 */
    private var qaJob: Job? = null

    /** 语音收音会话代号：停止/重新提问后递增，丢弃旧会话迟到的 partial/result/error。 */
    private var qaListenAttempt = 0

    fun onNameChange(value: String) = update { copy(name = value, nameFromAi = false, error = null) }
    fun onProductionDateChange(value: String) = update { copy(productionDate = value, error = null) }
    fun onExpiryDateChange(value: String) = update { copy(expiryDate = value, error = null) }

    /**
     * AI/扫码候选只做预填，仍须人工点「确认入库」才算落库。
     *
     * 合并语义：候选为空的字段**保留用户已填值**。旧实现把 `orEmpty()` 直接写回，
     * 一次「只扫到码」的识别会把用户手填的药名和日期清空，是「提示已填好、字段却是空的」的帮凶。
     */
    fun applyCandidate(candidate: MedicineCandidate) = update {
        val incomingName = candidate.name?.trim()?.takeIf { it.isNotEmpty() }
        val incomingProduction = candidate.productionDate?.trim()?.takeIf { it.isNotEmpty() }
        val incomingExpiry = candidate.expiryDate?.trim()?.takeIf { it.isNotEmpty() }
        copy(
            name = incomingName ?: name,
            nameFromAi = if (incomingName != null) true else nameFromAi,
            aiCandidate = candidate.copy(traceCode = candidate.traceCode ?: aiCandidate?.traceCode),
            productionDate = incomingProduction ?: productionDate,
            expiryDate = incomingExpiry ?: expiryDate,
            error = null,
        )
    }

    /** 进入视频引导录制：正面 4 秒准备 + 3 秒停稳 → 慢转 9 秒 → 背面 3 秒翻面 + 3 秒停稳，共 22 秒自动结束。 */
    fun startCapture() {
        startVideoSession()
    }

    /** 「重录」：留在录制态，从正面停 3 秒重新开始（取景器观察到 attempt 变化会重启录像）。 */
    fun restartVideoCapture() {
        if (_uiState.value.recognizing) return
        startVideoSession()
    }

    private fun startVideoSession() {
        clearQa()
        resetIssueTracking()
        rotateMidpointSpoken = false
        val state = _uiState.value
        val prompt = GuidanceSpeech.VIDEO_INTRO
        _uiState.value = state.copy(
            captureMode = true,
            videoRecording = true,
            videoPhase = VideoPhase.HOLD_FRONT,
            videoAttempt = state.videoAttempt + 1,
            phaseProgress = 0f,
            phaseRemainingMs = VideoCapturePlan.HOLD_FRONT_MS,
            capturedPhotos = emptyList(),
            recognitionPhotos = emptyList(),
            guidance = prompt,
            frameHint = defaultFrameHint(VideoPhase.HOLD_FRONT),
            frameTone = FrameTone.NEUTRAL,
            showInstruction = false,
            showRecognitionResult = false,
            savedMedicine = null,
            savedPackId = null,
            awaitingTagWrite = false,
            bindingTag = false,
            tagWriteMessage = null,
            tagWriteError = null,
            error = null,
            recognitionHint = null,
            recognizing = false,
        )
        voiceGuide.speak(prompt)
    }

    /**
     * 取景器每 100ms 回传录制已进行时长（毫秒），驱动阶段推进、倒计时/进度与语音引导。
     * 到达 22 秒自动请求收尾；阶段切换时播报新指令，旋转中段提醒一次。
     */
    fun onVideoTick(elapsedMs: Long) {
        val state = _uiState.value
        if (!state.captureMode || !state.videoRecording) return
        if (elapsedMs >= VideoCapturePlan.TOTAL_MS) {
            finishVideoCapture()
            return
        }
        val phase = VideoCapturePlan.phaseAt(elapsedMs)
        val progress = VideoCapturePlan.phaseProgress(elapsedMs)
        val remaining = VideoCapturePlan.phaseRemainingMs(elapsedMs)
        var next = state.copy(
            videoPhase = phase,
            phaseProgress = progress,
            phaseRemainingMs = remaining,
        )
        if (phase != state.videoPhase) {
            resetIssueTracking()
            val prompt = when (phase) {
                VideoPhase.ROTATE -> GuidanceSpeech.VIDEO_ROTATE
                VideoPhase.HOLD_BACK -> GuidanceSpeech.VIDEO_BACK_HOLD
                else -> state.guidance
            }
            next = next.copy(
                guidance = prompt,
                frameHint = defaultFrameHint(phase),
                frameTone = if (phase == VideoPhase.ROTATE) FrameTone.GOOD else FrameTone.NEUTRAL,
            )
            if (prompt != null) voiceGuide.speak(prompt)
        }
        if (phase == VideoPhase.ROTATE && !rotateMidpointSpoken &&
            elapsedMs >= VideoCapturePlan.ROTATE_MIDPOINT_MS
        ) {
            rotateMidpointSpoken = true
            voiceGuide.speak(GuidanceSpeech.VIDEO_ROTATE_HALFWAY, interrupt = false)
        }
        _uiState.value = next
    }

    /** 提前完成或 22 秒到时：请求取景器停止录像并抽帧，期间显示「正在处理视频…」。 */
    fun finishVideoCapture() {
        val state = _uiState.value
        if (!state.captureMode || !state.videoRecording) return
        resetIssueTracking()
        val prompt = GuidanceSpeech.VIDEO_FINISHED
        _uiState.value = state.copy(
            videoRecording = false,
            videoPhase = VideoPhase.FINISHING,
            phaseProgress = 1f,
            phaseRemainingMs = 0L,
            frameHint = "正在处理视频…",
            frameTone = FrameTone.GOOD,
            guidance = prompt,
        )
        voiceGuide.speak(prompt)
    }

    /**
     * 取景器停止录像并抽帧完成后的回调：
     * - 空帧/视频过短：退出录制并提示重录；
     * - 有帧：退出录制态、进入识别态并上传抽出的视频帧。
     */
    fun onVideoFramesReady(frames: List<CapturedPhoto>) {
        val state = _uiState.value
        if (!state.captureMode) return
        if (frames.isEmpty()) {
            resetIssueTracking()
            val message = GuidanceSpeech.VIDEO_EMPTY
            _uiState.value = state.copy(
                captureMode = false,
                videoRecording = false,
                videoPhase = VideoPhase.HOLD_FRONT,
                phaseProgress = 0f,
                phaseRemainingMs = 0L,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
                guidance = message,
                error = "视频太短或读取失败，请重新录一次",
            )
            voiceGuide.speak(message)
            return
        }
        _uiState.value = state.copy(
            captureMode = false,
            videoRecording = false,
            videoPhase = VideoPhase.HOLD_FRONT,
            phaseProgress = 0f,
            phaseRemainingMs = 0L,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            capturedPhotos = frames.take(MAX_CAPTURE_IMAGES),
            error = null,
        )
        recognizeCaptured()
    }

    /** 录像启动失败或录制中异常：退出录制态并给出可读错误与语音。 */
    fun onVideoCaptureFailed() {
        val state = _uiState.value
        if (!state.captureMode) return
        val message = "录像失败，请重试"
        resetIssueTracking()
        _uiState.value = state.copy(
            captureMode = false,
            videoRecording = false,
            videoPhase = VideoPhase.HOLD_FRONT,
            phaseProgress = 0f,
            phaseRemainingMs = 0L,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            guidance = message,
            error = message,
        )
        voiceGuide.speak(message)
    }

    /**
     * 取景器每约 200ms 回传一帧端侧质量样本：
     * 只用于实时画面提示与语音提醒（不再自动拍照）；旋转阶段忽略「晃动」且不播报问题，避免打断转动。
     */
    fun onFrameSample(sample: FrameSample) {
        val state = _uiState.value
        if (!state.captureMode || state.recognizing || !state.videoRecording) return
        if (state.videoPhase == VideoPhase.FINISHING) return

        val issue = judge.issueOf(sample)
        val visibleIssue = if (state.videoPhase == VideoPhase.ROTATE && issue == FrameIssue.MOVING) null else issue
        val hint = if (visibleIssue == null) defaultFrameHint(state.videoPhase) else frameHintFor(visibleIssue)
        val tone = when {
            visibleIssue != null -> FrameTone.WARN
            state.videoPhase == VideoPhase.ROTATE -> FrameTone.GOOD
            else -> FrameTone.NEUTRAL
        }
        if (state.frameHint != hint || state.frameTone != tone) {
            _uiState.value = state.copy(frameHint = hint, frameTone = tone)
        }
        if (state.videoPhase == VideoPhase.ROTATE) {
            resetIssueTracking()
        } else {
            speakIssueIfSettled(visibleIssue)
        }
    }

    /** 取消本次录制：退出录制态并清空照片/视频帧、语音与问答状态。 */
    fun cancelCapture() {
        resetIssueTracking()
        rotateMidpointSpoken = false
        cancelQaWork()
        voiceGuide.stop()
        update {
            copy(
                captureMode = false,
                videoRecording = false,
                videoPhase = VideoPhase.HOLD_FRONT,
                phaseProgress = 0f,
                phaseRemainingMs = 0L,
                capturedPhotos = emptyList(),
                recognitionPhotos = emptyList(),
                guidance = null,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
                showRecognitionResult = false,
                qaMessages = emptyList(),
                qaListening = false,
                qaPartial = "",
                qaThinking = false,
                qaSpeaking = false,
                qaError = null,
                error = null,
            )
        }
    }

    /** 重听当前引导（不重新采集、不查云端）。 */
    fun replayGuidance() {
        val text = _uiState.value.guidance ?: _uiState.value.frameHint ?: return
        voiceGuide.speak(text)
    }

    /** 相机权限被拒：提示去系统设置允许，退出录制态并语音说明。 */
    fun onCameraPermissionDenied() {
        val message = GuidanceSpeech.PERMISSION_DENIED
        resetIssueTracking()
        _uiState.value = _uiState.value.copy(
            captureMode = false,
            videoRecording = false,
            videoPhase = VideoPhase.HOLD_FRONT,
            phaseProgress = 0f,
            phaseRemainingMs = 0L,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            guidance = null,
            error = message,
        )
        voiceGuide.speak(message)
    }

    /** 相机启动失败（无后摄/被占用）：退出录制态并提示。 */
    fun onCameraUnavailable() {
        val message = GuidanceSpeech.CAMERA_UNAVAILABLE
        resetIssueTracking()
        _uiState.value = _uiState.value.copy(
            captureMode = false,
            videoRecording = false,
            videoPhase = VideoPhase.HOLD_FRONT,
            phaseProgress = 0f,
            phaseRemainingMs = 0L,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            guidance = null,
            error = message,
        )
        voiceGuide.speak(message)
    }

    /**
     * 开始识别已采集的视频抽帧/相册照片：一次上传全部图片（含条形码画面），成功只预填候选，仍须人工确认。
     * 失败大字提示 + 语音说明，不阻塞手动填写；已采集画面保留，方便直接「重新识别」。
     */
    fun recognizeCaptured() {
        val captured = _uiState.value.capturedPhotos
        val photos = captured.map {
            MedicinePhoto(face = it.face, bytes = it.bytes, label = it.label, capturedAtMs = it.capturedAtMs)
        }
        if (photos.isEmpty()) {
            update { copy(error = "请先录制药盒视频或选择照片") }
            return
        }
        val isVideo = RecognitionResultText.isVideoFrames(captured)
        cancelQaWork()
        _uiState.value = _uiState.value.copy(
            recognizing = true,
            error = null,
            recognitionHint = null,
            showRecognitionResult = false,
            qaMessages = emptyList(),
            qaListening = false,
            qaPartial = "",
            qaThinking = false,
            qaSpeaking = false,
            qaError = null,
        )
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByImage(photos)
                applyCandidate(candidate)
                val merged = _uiState.value
                // 同扫码路径：只有码、没读出药名/日期时不能播「信息已经填好」，也不进结果页
                val filled = !candidate.name.isNullOrBlank() ||
                    !candidate.productionDate.isNullOrBlank() || !candidate.expiryDate.isNullOrBlank()
                // 有识别结果时自动进入结果页并播报摘要（药名/生产日期/有效期 + 依据关键帧）
                val donePrompt = if (filled) {
                    RecognitionResultText.spokenSummary(
                        name = merged.name,
                        productionDate = merged.productionDate,
                        expiryDate = merged.expiryDate,
                        frames = captured,
                    )
                } else {
                    GuidanceSpeech.CANDIDATE_NONE
                }
                update {
                    copy(
                        recognizing = false,
                        captureMode = false,
                        capturedPhotos = emptyList(),
                        recognitionPhotos = captured.take(MAX_CAPTURE_IMAGES),
                        guidance = donePrompt,
                        recognitionHint = if (filled) {
                            if (isVideo) {
                                "已分析 ${photos.size} 帧视频画面，请核对下面信息"
                            } else {
                                "已分析 ${photos.size} 张照片，请核对下面信息"
                            }
                        } else {
                            "画面里没查出药名，请手动填写或重新录制"
                        },
                        showRecognitionResult = filled,
                        showInstruction = false,
                        instructionLoading = true,
                        instructionError = null,
                    )
                }
                voiceGuide.speak(donePrompt)
                // 识别成功后自动查说明书要点：显示在结果页里，失败不影响已填表单，可点「重新查询」重试
                loadInstruction(
                    name = candidate.name ?: _uiState.value.name,
                    code = candidate.traceCode,
                    autoOpenPanel = false,
                )
            } catch (e: AiRecognitionException) {
                val message = e.message ?: "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message) }
                voiceGuide.speak(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message) }
                voiceGuide.speak(message)
            }
        }
    }

    /**
     * 条码/追溯码识别：一次 [LookupDrugByCode] 同时给出码内确定日期、药品通用名候选与说明书要点。
     *
     * 提示文案按**实际填入的字段**给：只扫到一个普通商品码、查不出药名时，
     * 绝不播「信息已经填好」；有说明书要点时自动带出全屏面板。
     */
    fun recognizeByCode(rawCode: String) {
        val code = rawCode.trim()
        if (code.isEmpty()) {
            update { copy(error = "请输入包装上的条码或追溯码") }
            return
        }
        if (_uiState.value.recognizing) return
        cancelQaWork()
        _uiState.value = _uiState.value.copy(
            recognizing = true,
            error = null,
            recognitionHint = null,
            scannedCode = code,
            instruction = null,
            instructionError = null,
            showInstruction = false,
            showRecognitionResult = false,
            qaMessages = emptyList(),
            qaListening = false,
            qaPartial = "",
            qaThinking = false,
            qaSpeaking = false,
            qaError = null,
        )
        viewModelScope.launch {
            try {
                val result = lookupDrugByCode(code)
                applyCandidate(result.candidate)
                val hasName = !result.candidate.name.isNullOrBlank()
                val hasDate = !result.candidate.expiryDate.isNullOrBlank() ||
                    !result.candidate.productionDate.isNullOrBlank()
                val hint = when {
                    hasName -> "已根据条码给出候选，请核对下面信息"
                    hasDate -> "码里有日期，药名请补填或拍照识别"
                    else -> "只读到条码，没查出药名，请手动填写或拍照识别"
                }
                val prompt = when {
                    hasName -> GuidanceSpeech.CANDIDATE_READY
                    hasDate -> GuidanceSpeech.CANDIDATE_PARTIAL
                    else -> GuidanceSpeech.CANDIDATE_NONE
                }
                update {
                    copy(
                        recognizing = false,
                        captureMode = false,
                        guidance = prompt,
                        recognitionHint = hint,
                        instruction = result.instruction,
                        instructionLoading = false,
                        showInstruction = result.instruction != null,
                        instructionError = if (result.instruction == null) INSTRUCTION_MISSING else null,
                    )
                }
                voiceGuide.speak(prompt)
            } catch (e: AiRecognitionException) {
                val message = e.message ?: "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message, instructionLoading = false) }
                voiceGuide.speak(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message, instructionLoading = false) }
                voiceGuide.speak(message)
            }
        }
    }

    /**
     * 实时查说明书：非致命路径，失败只给「说明书没查到/查询失败」，绝不动已填表单。
     * [autoOpenPanel] 为 true 时查到后自动展开独立说明书面板；识别结果页内部查询传 false（结果页自己展示）。
     */
    private fun loadInstruction(name: String?, code: String?, autoOpenPanel: Boolean = true) {
        if (name.isNullOrBlank() && code.isNullOrBlank()) {
            update { copy(instructionLoading = false, instructionError = "请先识别药品或填写药名") }
            return
        }
        update { copy(instructionLoading = true, instructionError = null) }
        viewModelScope.launch {
            try {
                val instruction = lookupDrugInstruction(name = name, code = code)
                update {
                    copy(
                        instructionLoading = false,
                        instruction = instruction,
                        showInstruction = autoOpenPanel && instruction != null && !showRecognitionResult,
                        instructionError = if (instruction == null) INSTRUCTION_MISSING else null,
                    )
                }
            } catch (e: AiRecognitionException) {
                update { copy(instructionLoading = false, instructionError = e.message ?: INSTRUCTION_FAILED) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { copy(instructionLoading = false, instructionError = INSTRUCTION_FAILED) }
            }
        }
    }

    /** 点「说明书」入口：已有结果直接展开，否则按当前药名/最近一次扫码重查。 */
    fun openInstruction() {
        val state = _uiState.value
        if (state.instructionLoading) return
        if (state.instruction != null) {
            update { copy(showInstruction = true) }
        } else {
            loadInstruction(state.name, state.scannedCode ?: state.aiCandidate?.traceCode)
        }
    }

    /** 面板里「重新查询」：强制走一次实时查询，不动表单字段。 */
    fun retryInstruction() {
        val state = _uiState.value
        loadInstruction(
            name = state.name,
            code = state.scannedCode ?: state.aiCandidate?.traceCode,
            autoOpenPanel = !state.showRecognitionResult,
        )
    }

    fun closeInstruction() = update { copy(showInstruction = false) }

    /** 关闭识别结果页（返回已预填的录入表单），同时停止结果播报与语音问答收音。 */
    fun closeRecognitionResult() {
        cancelQaWork()
        voiceGuide.stop()
        update {
            copy(
                showRecognitionResult = false,
                qaMessages = emptyList(),
                qaListening = false,
                qaPartial = "",
                qaThinking = false,
                qaSpeaking = false,
                qaError = null,
            )
        }
    }

    /** 结果页「再听一遍」：先停掉流式播报，再重播药名/日期与关键帧依据摘要（走系统 TTS）。 */
    fun replayRecognitionSummary() {
        streamingTts.cancel()
        if (_uiState.value.qaSpeaking) update { copy(qaSpeaking = false) }
        val state = _uiState.value
        val summary = RecognitionResultText.spokenSummary(
            name = state.name,
            productionDate = state.productionDate,
            expiryDate = state.expiryDate,
            frames = state.recognitionPhotos,
        )
        voiceGuide.speak(summary)
    }

    /** 结果页语音提问：停止播报并开始流式收音（麦克风权限由页面先申请）。 */
    fun startQaListening() {
        val state = _uiState.value
        if (!state.showRecognitionResult || state.qaListening || state.qaThinking) return
        voiceGuide.stop()
        streamingTts.cancel()
        val attempt = ++qaListenAttempt
        update { copy(qaListening = true, qaPartial = "", qaSpeaking = false, qaError = null) }
        speechInput.start(
            onPartial = { text -> onQaSpeechPartial(attempt, text) },
            onResult = { text -> onQaSpeechResult(attempt, text) },
            onError = { message -> onQaSpeechError(attempt, message) },
        )
    }

    /** 再次点击取消收音（不触发提问）。 */
    fun stopQaListening() {
        if (!_uiState.value.qaListening) return
        qaListenAttempt += 1
        speechInput.stop()
        update { copy(qaListening = false, qaPartial = "") }
    }

    /** 麦克风权限被拒：给出可读提示并语音播报，不启动识别。 */
    fun onQaMicPermissionDenied() {
        val message = "需要麦克风权限才能语音提问，请在系统设置中允许"
        update { copy(qaListening = false, qaPartial = "", qaError = message) }
        voiceGuide.speak(message)
    }

    /** 直接提问（ASR 最终转写或快捷问题按钮）：记录问题 → 流式回答 → 分句流式播报。 */
    fun askQaQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        val state = _uiState.value
        if (question.isEmpty() || !state.showRecognitionResult || state.qaThinking) return
        askQa(question)
    }

    private fun onQaSpeechPartial(attempt: Int, text: String) {
        val state = _uiState.value
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaPartial = text) }
    }

    private fun onQaSpeechResult(attempt: Int, text: String) {
        val state = _uiState.value
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaListening = false, qaPartial = "") }
        val question = text.trim()
        if (question.isEmpty()) {
            val message = "没听清，请再说一遍"
            update { copy(qaError = message) }
            voiceGuide.speak(message)
            return
        }
        askQa(question)
    }

    private fun onQaSpeechError(attempt: Int, message: String) {
        val state = _uiState.value
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaListening = false, qaPartial = "", qaError = message) }
        voiceGuide.speak(message)
    }

    private fun askQa(question: String) {
        val state = _uiState.value
        if (state.qaThinking) return
        qaListenAttempt += 1
        speechInput.stop()
        voiceGuide.stop()
        qaJob?.cancel()
        streamingTts.cancel()
        val history = qaHistory(state.qaMessages)
        val context = qaContext(state)
        val splitter = QaSentenceSplitter()
        update {
            copy(
                qaMessages = qaMessages + QaMessage(fromUser = true, text = question),
                qaListening = false,
                qaPartial = "",
                qaThinking = true,
                qaSpeaking = true,
                qaError = null,
            )
        }
        val answerBuffer = StringBuilder()
        val ttsFailed = AtomicBoolean(false)
        val streamEnded = AtomicBoolean(false)
        streamingTts.start(
            onDone = { update { copy(qaSpeaking = false) } },
            onError = {
                ttsFailed.set(true)
                update { copy(qaSpeaking = false) }
                // 流式 TTS 在回答结束后才失败：这里补播完整回答；流式中失败则在结束时统一回退
                val answer = answerBuffer.toString().trim()
                if (streamEnded.get() && answer.isNotEmpty()) voiceGuide.speak(answer)
            },
        )
        qaJob = viewModelScope.launch {
            try {
                val answer = askMedicineQuestion(question, context, history) { delta ->
                    if (delta.isNotEmpty()) {
                        answerBuffer.append(delta)
                        val current = _uiState.value
                        val streamed = QaMessage(fromUser = false, text = answerBuffer.toString())
                        val messages = if (current.qaMessages.lastOrNull()?.fromUser == false) {
                            current.qaMessages.dropLast(1) + streamed
                        } else {
                            current.qaMessages + streamed
                        }
                        _uiState.value = current.copy(qaMessages = messages)
                        splitter.append(delta).forEach { sentence -> streamingTts.append(sentence) }
                    }
                }
                val finalText = answer.trim()
                update {
                    val messages = when {
                        finalText.isEmpty() -> qaMessages
                        qaMessages.lastOrNull()?.fromUser == false ->
                            qaMessages.dropLast(1) + QaMessage(fromUser = false, text = finalText)
                        else -> qaMessages + QaMessage(fromUser = false, text = finalText)
                    }
                    copy(qaThinking = false, qaMessages = messages)
                }
                streamEnded.set(true)
                if (ttsFailed.get()) {
                    if (finalText.isNotEmpty()) voiceGuide.speak(finalText)
                } else {
                    splitter.flush()?.let { streamingTts.append(it) }
                    streamingTts.finish()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiRecognitionException) {
                streamingTts.cancel()
                val message = e.message ?: QA_FAILED
                update { copy(qaThinking = false, qaSpeaking = false, qaError = message) }
                voiceGuide.speak(message)
            } catch (e: Exception) {
                streamingTts.cancel()
                update { copy(qaThinking = false, qaSpeaking = false, qaError = QA_FAILED) }
                voiceGuide.speak(QA_FAILED)
            }
        }
    }

    /** 把连续的用户提问 + 助手回答配对成历史轮次（未回答的问题不带入下一轮）。 */
    private fun qaHistory(messages: List<QaMessage>): List<MedicineQaExchange> {
        val exchanges = mutableListOf<MedicineQaExchange>()
        var pendingQuestion: String? = null
        messages.forEach { message ->
            if (message.fromUser) {
                pendingQuestion = message.text
            } else {
                val question = pendingQuestion
                if (question != null) {
                    exchanges += MedicineQaExchange(question, message.text)
                    pendingQuestion = null
                }
            }
        }
        return exchanges
    }

    private fun qaContext(state: UiState): MedicineQaContext = MedicineQaContext(
        name = state.name.trim().ifEmpty { state.instruction?.name.orEmpty() },
        productionDate = state.productionDate.trim().ifEmpty { null },
        expiryDate = state.expiryDate.trim().ifEmpty { null },
        traceCode = state.aiCandidate?.traceCode ?: state.scannedCode,
        instruction = state.instruction,
        fromVideo = RecognitionResultText.isVideoFrames(state.recognitionPhotos),
        today = LocalDate.now(),
    )

    /** 取消问答请求、停止收音与流式播报（不修改状态，由调用方统一 copy 清理）。 */
    private fun cancelQaWork() {
        qaListenAttempt += 1
        qaJob?.cancel()
        qaJob = null
        speechInput.stop()
        streamingTts.cancel()
    }

    /** 开始新一轮录制/识别前清空旧问答状态。 */
    private fun clearQa() {
        cancelQaWork()
        update {
            copy(
                qaMessages = emptyList(),
                qaListening = false,
                qaPartial = "",
                qaThinking = false,
                qaSpeaking = false,
                qaError = null,
            )
        }
    }

    /**
     * 相册导入：按选择顺序作为照片列表，走与视频抽帧完全相同的识别链路。
     * 已在识别中或空列表时忽略；导入的照片同样参与端侧条码解码，确认入库时一并落盘关联。
     */
    fun onPhotosImported(photos: List<CapturedPhoto>) {
        if (photos.isEmpty() || _uiState.value.recognizing) return
        cancelQaWork()
        _uiState.value = _uiState.value.copy(
            captureMode = false,
            videoRecording = false,
            capturedPhotos = photos.take(MAX_CAPTURE_IMAGES),
            recognitionPhotos = photos.take(MAX_CAPTURE_IMAGES),
            showRecognitionResult = false,
            qaMessages = emptyList(),
            qaListening = false,
            qaPartial = "",
            qaThinking = false,
            qaSpeaking = false,
            qaError = null,
            error = null,
        )
        recognizeCaptured()
    }

    /** 相册图片无法读取（格式不支持/被系统回收）时给出可读提示。 */
    fun onPhotosImportFailed() = update { copy(error = "相册照片读取失败，请换一张或改用录像") }

    /** 拍照扫码读到的码（含码型）：交给与手动输入相同的 AI 归纳链路。 */
    fun onBarcodeScanned(result: BarcodeResult) {
        val hint = if (result.kind == BarcodeKind.TRACE_CODE) "读到药品追溯码" else "读到包装条码"
        update { copy(recognitionHint = hint, error = null) }
        recognizeByCode(result.text)
    }

    /** 人工确认入库：1 批次 + 1 板 + 关联识别照片落库，成功后引导写标签。 */
    fun confirmAndSave() {
        val s = _uiState.value
        if (s.name.isBlank()) {
            update { copy(error = "药品名称不能为空，请重新录入") }
            return
        }
        // 优先用最近一次识别照片/视频帧；AI 失败但用户手动补全时，回退本次已采集的画面
        val photos = s.recognitionPhotos.ifEmpty { s.capturedPhotos }
            .take(MAX_CAPTURE_IMAGES)
            .map {
                MedicinePhoto(
                    face = it.face,
                    bytes = it.bytes,
                    label = it.label,
                    capturedAtMs = it.capturedAtMs,
                )
            }
        _uiState.value = s.copy(saving = true, error = null)
        viewModelScope.launch {
            _uiState.value = try {
                val saved = registerMedicine(
                    candidate = s.aiCandidate ?: MedicineCandidate(),
                    confirmedName = s.name,
                    // 传原始字符串（含空串）：ConfirmCandidate 会把空串规范成 null，
                    // 避免 RegisterMedicine 的 ?: candidate.xxx 把用户刚清掉的日期又填回来。
                    confirmedProductionDate = s.productionDate,
                    confirmedExpiryDate = s.expiryDate,
                    photos = photos,
                )
                cancelQaWork()
                if (_uiState.value.showRecognitionResult) voiceGuide.stop()
                _uiState.value.copy(
                    saving = false,
                    savedMedicine = saved.medicine,
                    savedPackId = saved.packId,
                    showRecognitionResult = false,
                    qaMessages = emptyList(),
                    qaListening = false,
                    qaPartial = "",
                    qaThinking = false,
                    qaSpeaking = false,
                    qaError = null,
                    // 照片/视频帧已由仓储落盘关联，释放内存中的 JPEG 字节
                    capturedPhotos = emptyList(),
                    recognitionPhotos = emptyList(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(saving = false, error = e.message ?: "保存失败，请重试")
            } catch (e: Exception) {
                _uiState.value.copy(saving = false, error = "保存失败，请重试")
            }
        }
    }

    /**
     * 生成写入 NFC 标签的自包含载荷文本（药名 + 生产日期 + 有效期至 + 追溯码）。
     * 尚未入库或药名过长无法写入时返回 null，由页面提示重新录入。
     */
    fun buildTagPayload(): String? {
        val medicine = _uiState.value.savedMedicine ?: return null
        return runCatching { NfcMedicinePayload.fromMedicine(medicine).encode() }.getOrNull()
    }

    /** 进入等待写标签状态：下一次 NFC 事件由页面转成写载荷 + 绑定 UID。 */
    fun startTagWrite() = update {
        copy(awaitingTagWrite = true, tagWriteMessage = null, tagWriteError = null)
    }

    /**
     * 离开录入页（返回主页）时取消等待写标签状态与语音引导。
     * 不取消的话返回后碰一下 NFC，MainActivity 仍会走写标签分支把标签写坏。
     */
    fun cancelTagWrite() {
        voiceGuide.stop()
        update {
            copy(
                awaitingTagWrite = false,
                bindingTag = false,
                tagWriteMessage = null,
                tagWriteError = null,
            )
        }
    }

    /**
     * NFC 写入结果回调：写成功才继续把 UID 绑定到本地档案。
     * [failureReason] 为 app 层给出的具体失败原因（如标签容量不足/只读/回读不一致），为空时用兜底文案。
     */
    fun onTagWritten(tagUid: String, written: Boolean, failureReason: String? = null) {
        if (!written) {
            update {
                copy(
                    awaitingTagWrite = false,
                    tagWriteError = failureReason ?: "标签写入失败，请换个标签或重试",
                )
            }
            return
        }
        val packId = _uiState.value.savedPackId
        if (packId.isNullOrBlank()) {
            update { copy(awaitingTagWrite = false, tagWriteError = "缺少药板信息，请重新录入") }
            return
        }
        update {
            copy(awaitingTagWrite = false, bindingTag = true, tagWriteMessage = null, tagWriteError = null)
        }
        viewModelScope.launch {
            _uiState.value = try {
                bindTag(tagUid, packId)
                _uiState.value.copy(bindingTag = false, tagWriteMessage = "标签写入成功，可以贴到药盒上了")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value.copy(
                    bindingTag = false,
                    tagWriteError = "标签已写入，但本机档案保存失败，请重新绑定",
                )
            }
        }
    }

    fun clearSaved() = update {
        copy(
            savedMedicine = null,
            savedPackId = null,
            awaitingTagWrite = false,
            bindingTag = false,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    override fun onCleared() {
        cancelQaWork()
        voiceGuide.stop()
        super.onCleared()
    }

    private fun defaultFrameHint(phase: VideoPhase): String = when (phase) {
        VideoPhase.HOLD_FRONT -> "请把药盒正面朝上，放进框里"
        VideoPhase.ROTATE -> "慢慢向右转一圈"
        VideoPhase.HOLD_BACK -> "请把药盒背面朝上，停 3 秒"
        VideoPhase.FINISHING -> "正在处理视频…"
    }

    private fun resetIssueTracking() {
        spokenIssue = null
        pendingIssue = null
        pendingIssueSamples = 0
    }

    /** 同一问题连续两帧才播报一次；恢复正常后允许下次再提醒。 */
    private fun speakIssueIfSettled(issue: FrameIssue?) {
        if (issue == null) {
            pendingIssue = null
            pendingIssueSamples = 0
            spokenIssue = null
            return
        }
        if (issue == spokenIssue) return
        if (pendingIssue == issue) {
            pendingIssueSamples += 1
        } else {
            pendingIssue = issue
            pendingIssueSamples = 1
        }
        if (pendingIssueSamples >= ISSUE_SPEAK_SAMPLES) {
            spokenIssue = issue
            voiceGuide.speak(frameHintFor(issue))
        }
    }

    private fun frameHintFor(issue: FrameIssue): String = GuidanceSpeech.issue(issue)

    private fun update(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block()
    }

    companion object {
        /** 一次识别最多 6 帧画面（视频抽帧/相册照片共用上限）。 */
        val MAX_CAPTURE_IMAGES: Int = VideoCapturePlan.MAX_FRAMES

        /** 同一取景问题连续出现多少帧才语音提醒（约 2×200ms）。 */
        const val ISSUE_SPEAK_SAMPLES = 2

        const val INSTRUCTION_MISSING = "说明书没查到，可点说明书重试"
        const val INSTRUCTION_FAILED = "说明书查询失败，请重试"

        /** 结果页语音问答失败兜底文案（同时用于界面提示与语音播报）。 */
        const val QA_FAILED = "问答失败，请重试"
    }
}
