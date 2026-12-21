package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineFormValidator
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.Pack
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.MedicineRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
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
    private val medicineRepository: MedicineRepository,
    askMedicineQuestion: AskMedicineQuestion,
    speechInput: SpeechInput,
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
        /** 药箱里已有相同追溯码药盒时的二次确认提示；非空时再点一次按钮才强制新增一盒。 */
        val duplicateWarning: String? = null,
        val savedDrug: Drug? = null,
        val savedPack: Pack? = null,
        /** 写标签前填写的药板数量（默认 1 板，上限 [Pack.MAX_BOARDS]）。 */
        val boardCount: Int = 1,
        /** 正在按板数生成药板槽位。 */
        val preparingTag: Boolean = false,
        /** 当前等待写入/正在写入的药板 id；null 表示未在写标签。 */
        val writingBoardId: String? = null,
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

    /** 结果页语音问答协作对象：收音/回答/播报状态机与主录入流程解耦。 */
    private val qa = QaController(
        scope = viewModelScope,
        speechInput = speechInput,
        streamingTts = streamingTts,
        voiceGuide = voiceGuide,
        askMedicineQuestion = askMedicineQuestion,
        readQa = { _uiState.value.toQaState() },
        writeQa = { qaState -> _uiState.value = _uiState.value.applyQa(qaState) },
        buildContext = { qaContext(_uiState.value) },
    )

    /** 视频引导采集状态机协作对象：阶段推进/取景提示/语音提醒内聚在此。 */
    private val capture = CaptureController(
        voiceGuide = voiceGuide,
        readState = { _uiState.value },
        writeState = { _uiState.value = it },
        onFramesReady = ::recognizeCaptured,
    )

    fun onNameChange(value: String) = update {
        copy(name = value, nameFromAi = false, error = null, duplicateWarning = null)
    }

    fun onProductionDateChange(value: String) = update {
        copy(productionDate = value, error = null, duplicateWarning = null)
    }

    fun onExpiryDateChange(value: String) = update {
        copy(expiryDate = value, error = null, duplicateWarning = null)
    }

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
            duplicateWarning = null,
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
        capture.start()
    }

    /** 取景器每 100ms 回传录制已进行时长（毫秒），驱动阶段推进、倒计时/进度与语音引导。 */
    fun onVideoTick(elapsedMs: Long) = capture.onTick(elapsedMs)

    /** 提前完成或 22 秒到时：请求取景器停止录像并抽帧。 */
    fun finishVideoCapture() = capture.finish()

    /** 取景器停止录像并抽帧完成后的回调：空帧提示重录，有帧进入识别。 */
    fun onVideoFramesReady(frames: List<CapturedPhoto>) = capture.onFramesReady(frames)

    /** 录像启动失败或录制中异常：退出录制态并给出可读错误与语音。 */
    fun onVideoCaptureFailed() = capture.onFailed()

    /** 取景器每约 200ms 回传一帧端侧质量样本：实时提示与语音提醒。 */
    fun onFrameSample(sample: FrameSample) = capture.onSample(sample)

    /** 取消本次录制：退出录制态并清空照片/视频帧、语音与问答状态。 */
    fun cancelCapture() {
        capture.cancel()
        qa.cancelWork()
        voiceGuide.stop()
        update {
            withQaCleared().copy(recognitionPhotos = emptyList(), showRecognitionResult = false)
        }
    }

    /** 重听当前引导（不重新采集、不查云端）。 */
    fun replayGuidance() = capture.replayGuidance()

    /** 相机权限被拒：提示去系统设置允许，退出录制态并语音说明。 */
    fun onCameraPermissionDenied() = capture.onPermissionDenied()

    /** 相机启动失败（无后摄/被占用）：退出录制态并提示。 */
    fun onCameraUnavailable() = capture.onUnavailable()

    /**
     * 开始识别已采集的视频抽帧/相册照片：一次上传全部图片（含条形码画面），成功只预填候选，仍须人工确认。
     * 失败大字提示 + 语音说明，不阻塞手动填写；已采集画面保留，方便直接「重新识别」。
     */
    fun recognizeCaptured() {
        val captured = _uiState.value.capturedPhotos
        val photos = captured.toMedicinePhotos()
        if (photos.isEmpty()) {
            update { copy(error = "请先录制药盒视频或选择照片") }
            return
        }
        val isVideo = RecognitionResultText.isVideoFrames(captured)
        qa.cancelWork()
        _uiState.value = _uiState.value.beginRecognition()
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
            } catch (e: Exception) {
                failRecognition(e)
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
        qa.cancelWork()
        _uiState.value = _uiState.value.beginRecognition().copy(
            scannedCode = code,
            instruction = null,
            instructionError = null,
            showInstruction = false,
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
            } catch (e: Exception) {
                failRecognition(e, clearInstructionLoading = true)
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
        qa.cancelWork()
        voiceGuide.stop()
        update { withQaCleared().copy(showRecognitionResult = false) }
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
    fun startQaListening() = qa.startListening()

    /** 再次点击取消收音（不触发提问）。 */
    fun stopQaListening() = qa.stopListening()

    /** 麦克风权限被拒：给出可读提示并语音播报，不启动识别。 */
    fun onQaMicPermissionDenied() = qa.onMicPermissionDenied()

    /** 直接提问（ASR 最终转写或快捷问题按钮）：记录问题 → 流式回答 → 分句流式播报。 */
    fun askQaQuestion(rawQuestion: String) = qa.askQuestion(rawQuestion)

    /** 开始新一轮录制/识别前清空旧问答状态。 */
    private fun clearQa() {
        qa.cancelWork()
        update { withQaCleared() }
    }

    /**
     * 相册导入：按选择顺序作为照片列表，走与视频抽帧完全相同的识别链路。
     * 已在识别中或空列表时忽略；导入的照片同样参与端侧条码解码，确认入库时一并落盘关联。
     */
    fun onPhotosImported(photos: List<CapturedPhoto>) {
        if (photos.isEmpty() || _uiState.value.recognizing) return
        qa.cancelWork()
        _uiState.value = _uiState.value.withQaCleared().copy(
            captureMode = false,
            videoRecording = false,
            capturedPhotos = photos.take(MAX_CAPTURE_IMAGES),
            recognitionPhotos = photos.take(MAX_CAPTURE_IMAGES),
            showRecognitionResult = false,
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

    /**
     * 人工确认入库：新增一盒（同药组自动并入）+ 关联识别照片落库，成功后引导写标签。
     * 药箱已有相同追溯码药盒时先给二次确认（可能重复扫了同一盒），[forceDuplicate] 为 true 才强制新增一盒；
     * 同名同效期允许，直接作为同药组的新一盒。
     */
    fun confirmAndSave(forceDuplicate: Boolean = false) {
        val s = _uiState.value
        if (s.saving) return
        MedicineFormValidator.validate(s.name, s.productionDate, s.expiryDate)?.let { message ->
            update { copy(error = message) }
            return
        }
        // 优先用最近一次识别照片/视频帧；AI 失败但用户手动补全时，回退本次已采集的画面
        val photos = s.recognitionPhotos.ifEmpty { s.capturedPhotos }
            .take(MAX_CAPTURE_IMAGES)
            .toMedicinePhotos()
        _uiState.value = s.copy(saving = true, error = null, duplicateWarning = null)
        viewModelScope.launch {
            try {
                if (!forceDuplicate) {
                    val duplicate = findDuplicate(s)
                    if (duplicate != null) {
                        _uiState.value = _uiState.value.copy(
                            saving = false,
                            duplicateWarning = "药箱里已有相同追溯码的「${duplicate.drug.name}」，可能重复扫了同一盒，确认要再新增一盒吗？",
                        )
                        return@launch
                    }
                }
                val saved = registerMedicine(
                    candidate = s.aiCandidate ?: MedicineCandidate(),
                    confirmedName = s.name,
                    // 传原始字符串（含空串）：ConfirmCandidate 会把空串规范成 null，
                    // 避免 RegisterMedicine 的 ?: candidate.xxx 把用户刚清掉的日期又填回来。
                    confirmedProductionDate = s.productionDate,
                    confirmedExpiryDate = s.expiryDate,
                    photos = photos,
                )
                qa.cancelWork()
                if (_uiState.value.showRecognitionResult) voiceGuide.stop()
                _uiState.value = _uiState.value.withQaCleared().copy(
                    saving = false,
                    savedDrug = saved.drug,
                    savedPack = saved.pack,
                    boardCount = 1,
                    preparingTag = false,
                    writingBoardId = null,
                    awaitingTagWrite = false,
                    bindingTag = false,
                    tagWriteMessage = null,
                    tagWriteError = null,
                    showRecognitionResult = false,
                    // 照片/视频帧已由仓储落盘关联，释放内存中的 JPEG 字节
                    capturedPhotos = emptyList(),
                    recognitionPhotos = emptyList(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: MedicineRepositoryException) {
                _uiState.value = _uiState.value.copy(saving = false, error = e.message ?: "保存失败，请重试")
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(saving = false, error = "保存失败，请重试")
            }
        }
    }

    /** 查重：只检查相同追溯码（可能重复扫同一盒）；读取失败不阻塞入库。 */
    private suspend fun findDuplicate(state: UiState): DuplicateMatch? {
        val code = (state.aiCandidate?.traceCode ?: state.scannedCode)?.trim().orEmpty()
        if (code.isEmpty()) return null
        val library = runCatching { medicineRepository.loadLibrary() }.getOrNull() ?: return null
        val pack = library.packs.firstOrNull { it.traceCode?.trim() == code } ?: return null
        val drug = library.drugOf(pack) ?: return null
        return DuplicateMatch(drug = drug, pack = pack)
    }

    private data class DuplicateMatch(val drug: Drug, val pack: Pack)

    /** 写标签前调整药板数量（默认 1 板）；已贴标签后不可再改。 */
    fun adjustBoardCount(delta: Int) = update {
        val pack = savedPack
        if (pack != null && pack.boundBoardCount > 0) return@update this
        copy(
            boardCount = (boardCount + delta).coerceIn(1, Pack.MAX_BOARDS),
            tagWriteError = null,
        )
    }

    /**
     * 生成写入 NFC 标签的自包含载荷（含当前药板号，如 1/3）。
     * 尚未入库或药名过长无法写入时返回 null，由页面提示重新录入。
     */
    fun buildTagPayload(): NfcMedicinePayload? {
        val state = _uiState.value
        val drug = state.savedDrug ?: return null
        val pack = state.savedPack ?: return null
        val board = state.writingBoardId?.let { pack.board(it) }
        val payload = NfcMedicinePayload.fromPack(drug, pack, board)
        return payload.takeIf { runCatching { it.encodeCandidates() }.isSuccess }
    }

    /**
     * 进入等待写标签状态：先按填写的板数生成药板槽位，再定位下一块未贴标签的药板；
     * 下一次 NFC 事件由页面转成写载荷 + 绑定 UID，成功后自动推进到下一板。
     */
    fun startTagWrite() {
        val state = _uiState.value
        val pack = state.savedPack ?: return
        if (state.preparingTag || state.bindingTag || state.awaitingTagWrite) return
        _uiState.value = state.copy(preparingTag = true, tagWriteMessage = null, tagWriteError = null)
        viewModelScope.launch {
            try {
                val prepared = medicineRepository.setBoardCount(pack.id, _uiState.value.boardCount)
                val latest = _uiState.value
                if (latest.savedPack?.id != pack.id) return@launch
                val next = prepared.boards.firstOrNull { it.nfcUid.isNullOrBlank() }
                if (next == null) {
                    _uiState.value = latest.copy(
                        savedPack = prepared,
                        boardCount = prepared.boards.size,
                        preparingTag = false,
                        awaitingTagWrite = false,
                        writingBoardId = null,
                        tagWriteMessage = "全部 ${prepared.boards.size} 板标签都已写好",
                    )
                } else {
                    _uiState.value = latest.copy(
                        savedPack = prepared,
                        boardCount = prepared.boards.size,
                        preparingTag = false,
                        awaitingTagWrite = true,
                        writingBoardId = next.id,
                        tagWriteError = null,
                        tagWriteMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    preparingTag = false,
                    awaitingTagWrite = false,
                    writingBoardId = null,
                    tagWriteError = e.message ?: "准备药板失败，请重试",
                )
            }
        }
    }

    /** 中途暂停连续写标签：保留已写进度，未写药板可稍后在药箱详情里补写。 */
    fun pauseTagWrite() {
        val state = _uiState.value
        val pack = state.savedPack
        val bound = pack?.boundBoardCount ?: 0
        val total = pack?.boards?.size ?: 0
        _uiState.value = state.copy(
            awaitingTagWrite = false,
            writingBoardId = null,
            preparingTag = false,
            tagWriteMessage = if (total > 0 && bound > 0 && bound < total) {
                "已写 $bound/$total 板，可稍后在药箱里继续补写"
            } else {
                state.tagWriteMessage
            },
        )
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
                writingBoardId = null,
                preparingTag = false,
                bindingTag = false,
                tagWriteMessage = null,
                tagWriteError = null,
            )
        }
    }

    /**
     * NFC 写入结果回调：写成功才继续把 UID 绑定到当前药板。
     * 绑定成功后若还有未贴标签的药板，自动进入下一板的等待写入状态；全部写完给出完成提示。
     * [failureReason] 为 app 层给出的具体失败原因（如标签容量不足/只读/回读不一致），为空时用兜底文案。
     */
    fun onTagWritten(tagUid: String, written: Boolean, failureReason: String? = null) {
        if (!written) {
            update {
                copy(
                    awaitingTagWrite = false,
                    writingBoardId = null,
                    tagWriteError = failureReason ?: "标签写入失败，请换个标签或重试",
                )
            }
            return
        }
        val state = _uiState.value
        val pack = state.savedPack
        val boardId = state.writingBoardId
        if (pack == null || boardId.isNullOrBlank()) {
            update {
                copy(
                    awaitingTagWrite = false,
                    writingBoardId = null,
                    tagWriteError = "缺少药板信息，请重新录入",
                )
            }
            return
        }
        update {
            copy(awaitingTagWrite = false, bindingTag = true, tagWriteMessage = null, tagWriteError = null)
        }
        viewModelScope.launch {
            try {
                val updated = bindTag(tagUid, pack.id, boardId)
                val writtenBoard = updated.board(boardId)
                val next = updated.boards.firstOrNull { it.nfcUid.isNullOrBlank() }
                val latest = _uiState.value
                if (next != null) {
                    _uiState.value = latest.copy(
                        savedPack = updated,
                        boardCount = updated.boards.size,
                        bindingTag = false,
                        writingBoardId = next.id,
                        awaitingTagWrite = true,
                        tagWriteMessage = "第 ${writtenBoard?.index ?: "?"} 板写入成功，请贴到药板上；再把第 ${next.index} 板标签靠近手机",
                    )
                } else {
                    _uiState.value = latest.copy(
                        savedPack = updated,
                        boardCount = updated.boards.size,
                        bindingTag = false,
                        writingBoardId = null,
                        awaitingTagWrite = false,
                        tagWriteMessage = "全部 ${updated.boards.size} 板标签写入成功，可以贴到药板上了",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    bindingTag = false,
                    writingBoardId = null,
                    tagWriteError = "标签已写入，但本机档案保存失败，请重新绑定",
                )
            }
        }
    }

    fun clearSaved() = update {
        copy(
            savedDrug = null,
            savedPack = null,
            boardCount = 1,
            preparingTag = false,
            writingBoardId = null,
            awaitingTagWrite = false,
            bindingTag = false,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    override fun onCleared() {
        qa.cancelWork()
        voiceGuide.stop()
        super.onCleared()
    }

    /** 识别失败统一收尾：保留取消语义，错误文案优先用领域异常消息。 */
    private fun failRecognition(e: Exception, clearInstructionLoading: Boolean = false) {
        if (e is CancellationException) throw e
        val message = (e as? AiRecognitionException)?.message ?: "识别失败，请重试或手动填写"
        update {
            copy(
                recognizing = false,
                error = message,
                instructionLoading = if (clearInstructionLoading) false else instructionLoading,
            )
        }
        voiceGuide.speak(message)
    }

    /** 清空结果页问答状态（消息/收音/转写/思考/播报/错误）。 */
    private fun UiState.withQaCleared(): UiState = copy(
        qaMessages = emptyList(),
        qaListening = false,
        qaPartial = "",
        qaThinking = false,
        qaSpeaking = false,
        qaError = null,
        duplicateWarning = null,
    )

    private fun qaContext(state: UiState): MedicineQaContext = MedicineQaContext(
        name = state.name.trim().ifEmpty { state.instruction?.name.orEmpty() },
        productionDate = state.productionDate.trim().ifEmpty { null },
        expiryDate = state.expiryDate.trim().ifEmpty { null },
        traceCode = state.aiCandidate?.traceCode ?: state.scannedCode,
        instruction = state.instruction,
        fromVideo = RecognitionResultText.isVideoFrames(state.recognitionPhotos),
        today = LocalDate.now(),
    )

    private fun UiState.toQaState(): QaUiState = QaUiState(
        enabled = showRecognitionResult,
        messages = qaMessages,
        listening = qaListening,
        partial = qaPartial,
        thinking = qaThinking,
        speaking = qaSpeaking,
        error = qaError,
    )

    private fun UiState.applyQa(qaState: QaUiState): UiState = copy(
        qaMessages = qaState.messages,
        qaListening = qaState.listening,
        qaPartial = qaState.partial,
        qaThinking = qaState.thinking,
        qaSpeaking = qaState.speaking,
        qaError = qaState.error,
    )

    /** 进入识别态：清空旧问答与错误/提示，并退出结果页。 */
    private fun UiState.beginRecognition(): UiState = withQaCleared().copy(
        recognizing = true,
        error = null,
        recognitionHint = null,
        showRecognitionResult = false,
    )

    private fun List<CapturedPhoto>.toMedicinePhotos(): List<MedicinePhoto> = map {
        MedicinePhoto(face = it.face, bytes = it.bytes, label = it.label, capturedAtMs = it.capturedAtMs)
    }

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
