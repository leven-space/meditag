package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.RealtimeGuidance
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.Drug
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineFormValidator
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.domain.scan.CodeEvidence
import com.meditag.domain.scan.CodeEvidenceMerger
import com.meditag.domain.scan.CodeFieldConflict
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.LookupDrugByCode
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import com.meditag.presentation.speech.GuidanceSpeech
import com.meditag.presentation.speech.VoiceGuide
import com.meditag.presentation.tracking.SubjectTrackingController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 取景框当前色调：NEUTRAL 等待，GOOD 达标，WARN 需调整或重复提醒。 */
enum class FrameTone { NEUTRAL, GOOD, WARN }

/**
 * 统一相机的工作模式（融合后不再有独立扫码会话/弹窗）：
 * - [AI]：默认的一体化自动识别——视频引导采集 + 帧质量/实时 AI + 静默码证据（码是 AI 的内置能力）；
 * - [SCAN]：相机内保留的次要「扫码模式」，交互式快速读码，供特殊场景（快速读码、AI/网络受阻降级）。
 *
 * 两种模式共用同一个 CameraX 会话，切换只改分析门控与叠加层，不重建相机。
 */
enum class CameraMode { AI, SCAN }

/**
 * 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。
 *
 * AI 识别流程：单个「AI 识别」入口 → 全屏相机引导录制药盒 360° 视频（正面 4 秒准备 + 3 秒停稳 →
 * 慢转 9 秒 → 背面 3 秒翻面 + 3 秒停稳，共 22 秒自动结束）→ 抽帧交给多模态模型一次识别 →
 * 自动打开「识别结果」页（关键信息加粗、AI 标注来源关键帧）；相册照片走同一识别链路。
 * 结果页不再内嵌问答与自动朗读，语音问答统一由 [com.meditag.presentation.assistant.AssistantViewModel] 承接。
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
    private val bindTag: BindTag,
    private val recognizeMedicine: RecognizeMedicine,
    private val lookupDrugByCode: LookupDrugByCode,
    private val lookupDrugInstruction: LookupDrugInstruction,
    private val medicineRepository: MedicineRepository,
    private val voiceGuide: VoiceGuide,
) : ViewModel() {

    /** 一张用于识别/入库的照片或视频抽帧：面标识 + JPEG + 可选视频帧标签/时间戳。 */
    data class CapturedPhoto(
        val face: MedicineFace,
        val bytes: ByteArray,
        val label: String? = null,
        val capturedAtMs: Long? = null,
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
        /** 统一相机当前模式（AI 一体化 / SCAN 次要快速扫码），默认 AI。 */
        val cameraMode: CameraMode = CameraMode.AI,
        /** 是否处于相机内全屏扫码模式（取代旧的独立 BarcodeScanDialog 与第二个 CameraX 会话）。 */
        val scanMode: Boolean = false,
        /** 扫码模式读到、待老人点「开始识别」确认的码（原 Dialog 局部 remembered 状态上移到 VM）。 */
        val pendingBarcode: BarcodeResult? = null,
        /** 每次「重新扫」递增，驱动相机会话清空扫码引擎闩并重新开始。 */
        val scanEpoch: Int = 0,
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
        /** 本次录制已进行的会话毫秒（实时引导引擎的统一时间基准，由 onVideoTick 更新）。 */
        val videoElapsedMs: Long = 0L,
        /** 录制中实时识别引导状态；非录制态为 null。 */
        val realtime: RealtimeGuidance? = null,
        /** 待识别/重试的照片或视频抽帧（视频抽帧最多 6 帧）。 */
        val capturedPhotos: List<CapturedPhoto> = emptyList(),
        /** 最近一次用于识别的照片或视频抽帧：确认入库时随档案一起持久化，保存成功后释放内存。 */
        val recognitionPhotos: List<CapturedPhoto> = emptyList(),
        /** AI 一体化采集期间静默读到码的瞬间额外抓取的「条码面」证据帧（最多 [MAX_CODE_EVIDENCE] 张）。 */
        val codeEvidencePhotos: List<CapturedPhoto> = emptyList(),
        /** 码内确定值与 AI 高置信值不一致的字段：识别结果页必须提示人工核对，不静默二选一。 */
        val codeConflicts: List<CodeFieldConflict> = emptyList(),
        /** 当前步骤的语音/字幕引导文案（「重听」重播这一句）。 */
        val guidance: String? = null,
        /** 取景框实时提示（太暗/太糊/拿稳/很好）。 */
        val frameHint: String? = null,
        val frameTone: FrameTone = FrameTone.NEUTRAL,
        /** 识别完成后的大字提示（按实际填入字段给文案，绝不空字段报「已填好」）。 */
        val recognitionHint: String? = null,
        /** 视频/照片识别成功后自动打开「识别结果」全屏页（关键信息加粗 + AI 标注）。 */
        val showRecognitionResult: Boolean = false,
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

    /**
     * 碰空白/外来标签分流进入时置 true：保存成功后自动接上既有写标签等待流程，
     * 老人不用再在入库成功页点一次「写标签」。返回/取消写标时解除，避免下次普通入库被误武装。
     */
    private var autoWriteAfterSave = false

    /** 由识别页「录入这盒药并写标签」调用：本次入库保存成功后自动开始写第一板。 */
    fun armWriteAfterSave() {
        autoWriteAfterSave = true
    }

    /**
     * 主体动态框追踪的高频状态持有者（独立 StateFlow，不进 [UiState]，避免每帧坐标触发整页重组）。
     * app 层 SubjectTrackerHub 在相机分析线程推送观测，SubjectTrackingOverlay 局部订阅绘制。
     */
    val trackingController: SubjectTrackingController = SubjectTrackingController()

    /** 视频引导采集状态机协作对象：阶段推进/取景提示/语音提醒内聚在此。 */
    private val capture = CaptureController(
        voiceGuide = voiceGuide,
        readState = { _uiState.value },
        writeState = { _uiState.value = it },
        onFramesReady = ::recognizeCaptured,
    )

    /**
     * 本次 AI 一体化采集内静默读码得到的码证据（与 [UiState.codeEvidencePhotos] 一一对应）。
     * 仅在主线程读写（相机引擎回调经 mainHandler post 到主线程），识别合并后清空。
     */
    private val codeEvidences = mutableListOf<CodeEvidence>()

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
     * 结果页内联修改追溯码：同步更新候选与扫码值，
     * 保证查重（findDuplicate）与确认入库（RegisterMedicine 取 candidate.traceCode）读到新值。
     */
    fun onTraceCodeChange(value: String) = update {
        val normalized = value.trim().ifEmpty { null }
        copy(
            scannedCode = normalized,
            aiCandidate = (aiCandidate ?: MedicineCandidate()).copy(traceCode = normalized),
            error = null,
            duplicateWarning = null,
        )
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
        capture.start()
    }

    /** 取景器每 100ms 回传录制已进行时长（毫秒），驱动阶段推进、倒计时/进度与语音引导。 */
    fun onVideoTick(elapsedMs: Long) = capture.onTick(elapsedMs)

    /** 提前完成或 22 秒到时：请求取景器停止录像并抽帧。 */
    fun finishVideoCapture() = capture.finish()

    /** 取景器停止录像并抽帧完成后的回调：空帧提示重录，有帧进入识别。 */
    fun onVideoFramesReady(frames: List<CapturedPhoto>) {
        capture.onFramesReady(frames)
        // 空帧不会进入识别：本轮静默码证据必须作废，否则老人原地重录另一盒药时，
        // 上一轮读到的追溯码/效期会被合并进新药档案，旧 CODE 照片也会随新 pack 落盘。
        if (frames.isEmpty()) discardCollectedCodeEvidence()
    }

    /** 录像启动失败或录制中异常：退出录制态并给出可读错误与语音。 */
    fun onVideoCaptureFailed() {
        capture.onFailed()
        discardCollectedCodeEvidence()
    }

    /** 取景器每约 200ms 回传一帧端侧质量样本：实时提示与语音提醒。 */
    fun onFrameSample(sample: FrameSample) = capture.onSample(sample)

    /**
     * 相机分析线程每帧询问是否需要把当前帧送去实时识别：
     * 引擎按预热/质量/节流/次数/在途情况门控；返回 true 时已占用名额，
     * 取景器必须编码该帧并调用 [onRealtimeFrameCaptured]，编码失败调 [onRealtimeFrameEncodeFailed]。
     */
    fun shouldGrabRealtimeFrame(sample: FrameSample): Boolean = capture.shouldGrabRealtimeFrame(sample)

    /**
     * 实时帧编码完成：单飞调用多模态识别，候选只预填表单并驱动引导，最终仍以录完的多帧识别为准。
     * 是否允许送帧由 RealtimeGuidanceEngine 预留名额（预热/节流/在途/次数）保证，这里不再读 UiState
     * 的在途标志——它由主线程节拍异步刷新，跨线程检查会因竞态丢掉已编码的帧。
     */
    fun onRealtimeFrameCaptured(bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByImage(
                    listOf(MedicinePhoto(MedicineFace.FRONT, bytes, label = "实时画面")),
                )
                // 空字段保留已填/已识别值，避免一次缺字段的响应清空表单
                update {
                    copy(
                        name = candidate.name?.takeIf { it.isNotBlank() } ?: name,
                        nameFromAi = if (!candidate.name.isNullOrBlank()) true else nameFromAi,
                        productionDate = candidate.productionDate?.takeIf { it.isNotBlank() } ?: productionDate,
                        expiryDate = candidate.expiryDate?.takeIf { it.isNotBlank() } ?: expiryDate,
                    )
                }
                capture.onRealtimeCandidate(candidate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 实时引导识别失败不打扰老人、不打断录制：释放名额等待下一节流窗口
                capture.onRealtimeFrameFailed()
            }
        }
    }

    /** 相机侧实时帧编码失败：释放引擎在途名额。 */
    fun onRealtimeFrameEncodeFailed() = capture.onRealtimeFrameFailed()

    /**
     * AI 一体化采集期间静默读到码、并在命中瞬间抓到当前帧：按码文本去重，最多保留
     * [MAX_CODE_EVIDENCE] 个不同码；码结构化证据进 [codeEvidences]，证据帧进
     * [UiState.codeEvidencePhotos]，等录完多帧识别时由 [CodeEvidenceMerger] 保守合并并随档案落盘。
     *
     * 仅在采集态接收；扫码模式（INTERACTIVE）走 [onScanCodeFound]，不产生证据帧。
     */
    fun onCodeEvidenceCaptured(result: BarcodeResult, jpeg: ByteArray) {
        if (!_uiState.value.captureMode) return
        if (codeEvidences.any { it.rawCode == result.text }) return
        if (codeEvidences.size >= MAX_CODE_EVIDENCE) return
        codeEvidences += CodeEvidence.from(result, System.currentTimeMillis())
        val photo = CapturedPhoto(MedicineFace.CODE, jpeg, label = result.text)
        update { copy(codeEvidencePhotos = codeEvidencePhotos + photo) }
    }

    /**
     * 把本次采集攒下的码证据依次保守合并进 AI 候选：空/低置信字段用码内确定值补，
     * 高置信冲突保留 AI 值并产出 [CodeFieldConflict] 供结果页提示人工核对。
     * 无码证据时原样返回，保证既有纯视频识别路径与单测行为不变。
     */
    private fun mergeCollectedCodeEvidence(
        aiCandidate: MedicineCandidate,
    ): Pair<MedicineCandidate, List<CodeFieldConflict>> {
        if (codeEvidences.isEmpty()) return aiCandidate to emptyList()
        var current = aiCandidate
        val conflicts = mutableListOf<CodeFieldConflict>()
        for (evidence in codeEvidences) {
            val merged = CodeEvidenceMerger.merge(current, evidence)
            current = merged.candidate
            conflicts += merged.conflicts
        }
        // 同一字段+同一码值只提示一次（多个码可能解析出相同日期）。
        return current to conflicts.distinctBy { it.field to it.codeValue }
    }

    /** 取消本次录制：退出录制态并清空照片/视频帧/码证据，停止采集语音。 */
    fun cancelCapture() {
        capture.cancel()
        voiceGuide.stop()
        codeEvidences.clear()
        update {
            copy(
                recognitionPhotos = emptyList(),
                codeEvidencePhotos = emptyList(),
                codeConflicts = emptyList(),
                showRecognitionResult = false,
            )
        }
    }

    /**
     * 一次采集未进入识别即终止（空帧/录像失败/权限或相机不可用）：丢弃本轮静默码证据与冲突提示。
     * 识别成功路径不能在这里清——码证据要保留到 [recognizeCaptured] 完成合并并随档案落盘之后，
     * 成功态自身会清空 codeEvidencePhotos；主动取消走 [cancelCapture] 的原子清理。
     */
    private fun discardCollectedCodeEvidence() {
        if (codeEvidences.isEmpty() &&
            _uiState.value.codeEvidencePhotos.isEmpty() &&
            _uiState.value.codeConflicts.isEmpty()
        ) {
            return
        }
        codeEvidences.clear()
        update { copy(codeEvidencePhotos = emptyList(), codeConflicts = emptyList()) }
    }

    /** 重听当前引导（不重新采集、不查云端）。 */
    fun replayGuidance() = capture.replayGuidance()

    /** 相机权限被拒：提示去系统设置允许，退出录制态并语音说明。 */
    fun onCameraPermissionDenied() {
        capture.onPermissionDenied()
        discardCollectedCodeEvidence()
    }

    /** 相机启动失败（无后摄/被占用）：退出录制态并提示。 */
    fun onCameraUnavailable() {
        capture.onUnavailable()
        discardCollectedCodeEvidence()
    }

    /**
     * 开始识别已采集的视频抽帧/相册照片：一次上传全部图片（含条形码画面），成功只预填候选，仍须人工确认。
     * 失败大字提示 + 语音说明，不阻塞手动填写；已采集画面保留，方便直接「重新识别」。
     */
    fun recognizeCaptured() {
        val captured = _uiState.value.capturedPhotos
        val codePhotos = _uiState.value.codeEvidencePhotos
        val photos = captured.toMedicinePhotos()
        if (photos.isEmpty()) {
            update { copy(error = "请先录制药盒视频或选择照片") }
            return
        }
        val isVideo = RecognitionResultText.isVideoFrames(captured)
        _uiState.value = _uiState.value.beginRecognition()
        viewModelScope.launch {
            try {
                val aiCandidate = recognizeMedicine.recognizeByImage(photos)
                // 把 AI 采集期间静默读到的条码/追溯码证据保守合并进候选（空/低置信补全、高置信冲突标记）。
                val (candidate, codeConflicts) = mergeCollectedCodeEvidence(aiCandidate)
                codeEvidences.clear()
                applyCandidate(candidate)
                // 视频/相册帧 + 条码面证据帧一起关联落盘（证据帧不送 AI，码已在端侧解出结构化字段）。
                val persistedPhotos = (captured + codePhotos)
                    .take(MAX_CAPTURE_IMAGES + MAX_CODE_EVIDENCE)
                // 同扫码路径：只有码、没读出药名/日期时不能播「信息已经填好」，也不进结果页
                val filled = !candidate.name.isNullOrBlank() ||
                    !candidate.productionDate.isNullOrBlank() || !candidate.expiryDate.isNullOrBlank()
                // 有识别结果时自动进入结果页；引导语只保留为状态文案，不再自动语音播报
                val donePrompt = if (filled) GuidanceSpeech.CANDIDATE_READY else GuidanceSpeech.CANDIDATE_NONE
                update {
                    copy(
                        recognizing = false,
                        captureMode = false,
                        capturedPhotos = emptyList(),
                        recognitionPhotos = persistedPhotos,
                        codeEvidencePhotos = emptyList(),
                        codeConflicts = codeConflicts,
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

    /** 关闭识别结果页（返回已预填的录入表单），同时停止残留语音。 */
    fun closeRecognitionResult() {
        voiceGuide.stop()
        update { copy(showRecognitionResult = false, codeConflicts = emptyList()) }
    }

    /**
     * 相册导入：按选择顺序作为照片列表，走与视频抽帧完全相同的识别链路。
     * 已在识别中或空列表时忽略；导入的照片同样参与端侧条码解码，确认入库时一并落盘关联。
     */
    fun onPhotosImported(photos: List<CapturedPhoto>) {
        if (photos.isEmpty() || _uiState.value.recognizing) return
        _uiState.value = _uiState.value.copy(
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

    /**
     * 打开相机内「扫码模式」：与 AI 自动识别共用同一个 CameraX 会话，仅切换分析门控与叠加层，
     * 不再弹出独立 Dialog / 拉起第二个相机会话。
     */
    fun openScanMode() {
        if (_uiState.value.recognizing) return
        update {
            copy(
                scanMode = true,
                cameraMode = CameraMode.SCAN,
                pendingBarcode = null,
                error = null,
            )
        }
    }

    /** 退出扫码模式回到 AI 相机（不识别暂存码）。 */
    fun closeScanMode() {
        update {
            copy(
                scanMode = false,
                cameraMode = CameraMode.AI,
                pendingBarcode = null,
            )
        }
    }

    /** 相机内 AI/扫码模式切换；切换不重建相机会话。 */
    fun switchCameraMode(mode: CameraMode) {
        if (mode == CameraMode.SCAN) openScanMode() else closeScanMode()
    }

    /** 扫码模式内一键切回 AI 一体化识别并直接开始视频引导采集（同一会话，仅切换门控与叠加层）。 */
    fun switchToAiCapture() {
        update {
            copy(
                scanMode = false,
                cameraMode = CameraMode.AI,
                pendingBarcode = null,
            )
        }
        startCapture()
    }

    /**
     * 扫码引擎读到码：只暂存到 [UiState.pendingBarcode]，等老人点「开始识别」，
     * 保留旧 BarcodeScanDialog「避免误扫直接改表单」的确认语义。
     */
    fun onScanCodeFound(result: BarcodeResult) {
        update { if (scanMode) copy(pendingBarcode = result) else this }
    }

    /** 「重新扫」：清空暂存码并递增 [UiState.scanEpoch]，驱动取景器重置扫码引擎闩。 */
    fun rescanBarcode() {
        update { copy(pendingBarcode = null, scanEpoch = scanEpoch + 1) }
    }

    /** 扫码模式点「开始识别」：先退出扫码模式回到 AI 相机，再走与旧链路一致的码识别。 */
    fun confirmScannedCode() {
        val result = _uiState.value.pendingBarcode ?: return
        update {
            copy(
                scanMode = false,
                cameraMode = CameraMode.AI,
                pendingBarcode = null,
            )
        }
        onBarcodeScanned(result)
    }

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
        // 优先用最近一次识别照片/视频帧（含条码面证据帧）；AI 失败但用户手动补全时，回退本次已采集的画面
        val photos = s.recognitionPhotos.ifEmpty { s.capturedPhotos }
            .take(MAX_CAPTURE_IMAGES + MAX_CODE_EVIDENCE)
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
                if (_uiState.value.showRecognitionResult) voiceGuide.stop()
                _uiState.value = _uiState.value.copy(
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
                    // 照片/视频帧/码证据已由仓储落盘关联，释放内存中的 JPEG 字节
                    capturedPhotos = emptyList(),
                    recognitionPhotos = emptyList(),
                    codeEvidencePhotos = emptyList(),
                    codeConflicts = emptyList(),
                )
                // 碰一碰分流进入：保存成功即自动武装第一板写入
                if (autoWriteAfterSave) {
                    autoWriteAfterSave = false
                    startTagWrite()
                }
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
        autoWriteAfterSave = false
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
    }

    /** 进入识别态：清空错误/提示，并退出结果页。 */
    private fun UiState.beginRecognition(): UiState = copy(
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

        /** AI 采集期间最多留存 3 个不同码的条码面证据帧。 */
        const val MAX_CODE_EVIDENCE = 3

        /** 同一取景问题连续出现多少帧才语音提醒（约 2×200ms）。 */
        const val ISSUE_SPEAK_SAMPLES = 2

        const val INSTRUCTION_MISSING = "说明书没查到，可点说明书重试"
        const val INSTRUCTION_FAILED = "说明书查询失败，请重试"
    }
}
