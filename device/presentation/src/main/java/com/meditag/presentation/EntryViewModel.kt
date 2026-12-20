package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.capture.AutoCaptureJudge
import com.meditag.domain.capture.CaptureDecision
import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.FrameSampler
import com.meditag.domain.capture.ImageFingerprint
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 取景框当前色调：NEUTRAL 等待，GOOD 达标，WARN 需调整或重复提醒。 */
enum class FrameTone { NEUTRAL, GOOD, WARN }

/**
 * 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。
 *
 * AI 识别流程：单个「AI 识别」入口 → 实时取景语音引导、框内达标自动拍照（六面依次引导）→
 * 同面重复拍照拦截（可手动确认「仍然拍」）→ 6 面/全部跳过完自动上传云端一次识别。
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
    private val bindTag: BindTag,
    private val recognizeMedicine: RecognizeMedicine,
    private val voiceGuide: VoiceGuide,
) : ViewModel() {

    /** 已拍下的一面：面标识 + 压缩后 JPEG + 用于重复检测的感知哈希。 */
    data class CapturedFace(
        val face: MedicineFace,
        val bytes: ByteArray,
        val fingerprint: Long,
    )

    /** 取景器执行拍照的请求：id 单调递增，viewfinder 观察到新 id 时调 ImageCapture 拍照。 */
    data class CaptureRequest(
        val id: Long,
        val face: MedicineFace,
        val allowDuplicate: Boolean,
    )

    /** 与已拍面过像时的提示信息：当前面与哪一面重复。 */
    data class DuplicateFace(
        val current: MedicineFace,
        val matches: MedicineFace,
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
        /** 实时取景采集态：true 时展示取景器与语音引导。 */
        val captureMode: Boolean = false,
        /** 已拍下的面（按拍摄顺序，最多 6 张），一次上传给云端分析。 */
        val capturedFaces: List<CapturedFace> = emptyList(),
        /** 当前正在引导拍摄的面。 */
        val currentFace: MedicineFace = MedicineFace.FRONT,
        /** 当前步骤的语音/字幕引导文案（「重听」重播这一句）。 */
        val guidance: String? = null,
        /** 取景框实时提示（太暗/太糊/拿稳/很好）。 */
        val frameHint: String? = null,
        val frameTone: FrameTone = FrameTone.NEUTRAL,
        /** 正在拍照：等取景器回调照片，期间不再接受新的自动拍照。 */
        val capturing: Boolean = false,
        /** 非空时取景器执行一次拍照；拍照回调时按 id 核对。 */
        val captureRequest: CaptureRequest? = null,
        /** 当前面与已拍面过像，暂停自动拍照，等用户确认「仍然拍」或「翻到下一面」。 */
        val duplicate: DuplicateFace? = null,
        /** 刚拍好的面（用于界面闪一下「第 N 面拍好了」）。 */
        val lastCaptured: MedicineFace? = null,
        /** 识别完成后的大字提示。 */
        val recognitionHint: String? = null,
        val savedMedicine: Medicine? = null,
        val savedPackId: String? = null,
        /** 等待用户把标签靠近手机写入；为 true 时 NFC 事件走写标签分支。 */
        val awaitingTagWrite: Boolean = false,
        val bindingTag: Boolean = false,
        val tagWriteMessage: String? = null,
        val tagWriteError: String? = null,
        val error: String? = null,
        /** 设备令牌失效：引导用户回到配对页重新绑定。 */
        val needsPairing: Boolean = false,
    ) {
        /** 兼容上传与计数：只取各面字节。 */
        val capturedImages: List<ByteArray> get() = capturedFaces.map { it.bytes }

        /** 当前面序号（1 起）。 */
        val currentFaceNumber: Int get() = currentFace.order + 1

        /** 是否已拍满 6 面。 */
        val allFacesCaptured: Boolean get() = capturedFaces.size >= MAX_CAPTURE_IMAGES
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val judge = AutoCaptureJudge()
    private val sampler = FrameSampler()
    private var requestSeq = 0L

    /** 语音防打扰：同一问题连续出现 2 帧才播报一次，换问题/恢复正常后复位。 */
    private var spokenIssue: FrameIssue? = null
    private var pendingIssue: FrameIssue? = null
    private var pendingIssueSamples = 0

    fun onNameChange(value: String) = update { copy(name = value, nameFromAi = false, error = null) }
    fun onProductionDateChange(value: String) = update { copy(productionDate = value, error = null) }
    fun onExpiryDateChange(value: String) = update { copy(expiryDate = value, error = null) }

    /** AI/扫码候选只做预填，仍须人工点「确认入库」才算落库。 */
    fun applyCandidate(candidate: MedicineCandidate) = update {
        copy(
            name = candidate.name.orEmpty(),
            nameFromAi = !candidate.name.isNullOrBlank(),
            aiCandidate = candidate,
            productionDate = candidate.productionDate.orEmpty(),
            expiryDate = candidate.expiryDate.orEmpty(),
            error = null,
        )
    }

    /** 进入实时取景采集：从正面开始，语音提示把药盒正面放进框里。 */
    fun startCapture() {
        resetCaptureTracking()
        val prompt = facePrompt(MedicineFace.FRONT, capturedCount = 0)
        _uiState.value = _uiState.value.copy(
            captureMode = true,
            capturedFaces = emptyList(),
            currentFace = MedicineFace.FRONT,
            guidance = prompt,
            frameHint = "请把药盒的正面放进框里",
            frameTone = FrameTone.NEUTRAL,
            capturing = false,
            captureRequest = null,
            duplicate = null,
            lastCaptured = null,
            error = null,
            recognitionHint = null,
        )
        voiceGuide.speak(prompt)
    }

    /**
     * 取景器每约 200ms 回传一帧端侧评估样本：
     * 连续达标 → 自动发起拍照请求；不达标 → 更新取景提示，同一问题稳定出现后语音提醒。
     */
    fun onFrameSample(sample: FrameSample) {
        val state = _uiState.value
        if (!state.captureMode || state.recognizing || state.capturing) return
        if (state.duplicate != null || state.savedMedicine != null) return

        when (val decision = judge.evaluate(sample)) {
            is CaptureDecision.Ready -> {
                resetIssueTracking()
                judge.reset()
                sampler.reset()
                _uiState.value = state.copy(
                    capturing = true,
                    frameHint = "正在拍照…",
                    frameTone = FrameTone.GOOD,
                    captureRequest = CaptureRequest(
                        id = ++requestSeq,
                        face = state.currentFace,
                        allowDuplicate = false,
                    ),
                )
            }

            is CaptureDecision.Adjusting -> {
                val tone = if (decision.issue == null) FrameTone.GOOD else FrameTone.WARN
                val hint = frameHintFor(decision.issue)
                if (state.frameHint != hint || state.frameTone != tone) {
                    _uiState.value = state.copy(frameHint = hint, frameTone = tone)
                }
                speakIssueIfSettled(decision.issue)
            }
        }
    }

    /** 手动拍照（兜底）：绕过质量判定，但仍做重复检测。 */
    fun requestManualCapture() {
        val state = _uiState.value
        if (!state.captureMode || state.recognizing || state.capturing || state.duplicate != null) return
        resetIssueTracking()
        judge.reset()
        sampler.reset()
        _uiState.value = state.copy(
            capturing = true,
            frameHint = "正在拍照…",
            frameTone = FrameTone.GOOD,
            captureRequest = CaptureRequest(
                id = ++requestSeq,
                face = state.currentFace,
                allowDuplicate = false,
            ),
        )
    }

    /**
     * 取景器拍照回调（自动/手动共用）：空照片提示重拍；与已拍面过像时暂停并询问；
     * 否则收下这一面并推进到下一面，六面走完自动开始云端识别。
     */
    fun onPhotoCaptured(requestId: Long, bytes: ByteArray, fingerprint: Long) {
        val state = _uiState.value
        val request = state.captureRequest ?: return
        if (request.id != requestId || !state.captureMode) return

        if (bytes.isEmpty()) {
            judge.reset()
            sampler.reset()
            val hint = "照片读取失败，请重拍这一面"
            _uiState.value = state.copy(
                capturing = false,
                captureRequest = null,
                frameTone = FrameTone.WARN,
                frameHint = hint,
                guidance = hint,
            )
            voiceGuide.speak(hint)
            return
        }

        if (!request.allowDuplicate) {
            val matched = state.capturedFaces.firstOrNull {
                ImageFingerprint.isDuplicate(fingerprint, it.fingerprint)
            }
            if (matched != null) {
                val prompt = duplicatePrompt(matched.face)
                judge.reset()
                sampler.reset()
                resetIssueTracking()
                _uiState.value = state.copy(
                    capturing = false,
                    captureRequest = null,
                    duplicate = DuplicateFace(current = request.face, matches = matched.face),
                    frameHint = "这一面好像拍过了",
                    frameTone = FrameTone.WARN,
                    guidance = prompt,
                )
                voiceGuide.speak(prompt)
                return
            }
        }

        val updatedFaces = state.capturedFaces + CapturedFace(request.face, bytes, fingerprint)
        val next = request.face.next()
        if (next == null) {
            _uiState.value = state.copy(
                capturedFaces = updatedFaces,
                capturing = false,
                captureRequest = null,
                duplicate = null,
                lastCaptured = request.face,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
            )
            finishFaceSequence()
            return
        }

        judge.reset()
        sampler.reset()
        resetIssueTracking()
        val prompt = facePrompt(next, capturedCount = updatedFaces.size)
        _uiState.value = state.copy(
            capturedFaces = updatedFaces,
            currentFace = next,
            capturing = false,
            captureRequest = null,
            duplicate = null,
            lastCaptured = request.face,
            frameHint = "请把药盒的${next.label}放进框里",
            frameTone = FrameTone.NEUTRAL,
            guidance = prompt,
        )
        voiceGuide.speak(prompt)
    }

    /** 重复提醒里选「确实另一面，仍然拍」：带着 allowDuplicate 重新发起拍照。 */
    fun captureDespiteDuplicate() {
        val state = _uiState.value
        val duplicate = state.duplicate ?: return
        if (!state.captureMode || state.capturing) return
        resetIssueTracking()
        judge.reset()
        sampler.reset()
        _uiState.value = state.copy(
            duplicate = null,
            capturing = true,
            frameHint = "正在拍照…",
            frameTone = FrameTone.GOOD,
            captureRequest = CaptureRequest(
                id = ++requestSeq,
                face = duplicate.current,
                allowDuplicate = true,
            ),
        )
    }

    /** 重复提醒里选「翻到下一面」：当前面不再拍，直接推进。 */
    fun skipDuplicateFace() {
        val state = _uiState.value
        if (!state.captureMode || state.duplicate == null) return
        _uiState.value = state.copy(duplicate = null)
        advanceWithoutPhoto()
    }

    /** 跳过当前面（老人认为这一面不需要拍/拍不到时）。 */
    fun skipCurrentFace() {
        val state = _uiState.value
        if (!state.captureMode || state.recognizing || state.capturing) return
        advanceWithoutPhoto()
    }

    private fun advanceWithoutPhoto() {
        val state = _uiState.value
        val next = state.currentFace.next()
        resetCaptureTracking()
        if (next == null) {
            _uiState.value = state.copy(
                duplicate = null,
                capturing = false,
                captureRequest = null,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
            )
            finishFaceSequence()
            return
        }
        val prompt = facePrompt(next, capturedCount = state.capturedFaces.size)
        _uiState.value = state.copy(
            currentFace = next,
            duplicate = null,
            capturing = false,
            captureRequest = null,
            frameHint = "请把药盒的${next.label}放进框里",
            frameTone = FrameTone.NEUTRAL,
            guidance = prompt,
        )
        voiceGuide.speak(prompt)
    }

    /** 六面已全部处理（拍下或跳过）：至少 1 张则自动开始云端识别，否则提示。 */
    private fun finishFaceSequence() {
        val state = _uiState.value
        if (state.capturedFaces.isEmpty()) {
            _uiState.value = state.copy(
                captureMode = false,
                currentFace = MedicineFace.FRONT,
                guidance = null,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
                capturing = false,
                captureRequest = null,
                duplicate = null,
                error = "请至少拍 1 面照片",
            )
            return
        }
        val count = state.capturedFaces.size
        val prompt = if (count >= MAX_CAPTURE_IMAGES) {
            "6 面都拍好了，正在帮您识别，请稍等"
        } else {
            "照片拍好了，正在帮您识别，请稍等"
        }
        _uiState.value = state.copy(
            captureMode = false,
            guidance = prompt,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            capturing = false,
            captureRequest = null,
            duplicate = null,
        )
        voiceGuide.speak(prompt)
        recognizeCaptured()
    }

    /** 清空重拍：留在采集态，从正面重新开始引导。 */
    fun clearCapturedImages() {
        val state = _uiState.value
        if (state.recognizing || state.capturing) return
        resetCaptureTracking()
        val prompt = facePrompt(MedicineFace.FRONT, capturedCount = 0)
        _uiState.value = state.copy(
            capturedFaces = emptyList(),
            currentFace = MedicineFace.FRONT,
            guidance = prompt,
            frameHint = "请把药盒的正面放进框里",
            frameTone = FrameTone.NEUTRAL,
            duplicate = null,
            captureRequest = null,
            lastCaptured = null,
            error = null,
        )
        if (state.captureMode) voiceGuide.speak(prompt)
    }

    /** 取消本次采集：退出采集态并清空照片与语音。 */
    fun cancelCapture() {
        resetCaptureTracking()
        voiceGuide.stop()
        update {
            copy(
                captureMode = false,
                capturedFaces = emptyList(),
                currentFace = MedicineFace.FRONT,
                guidance = null,
                frameHint = null,
                frameTone = FrameTone.NEUTRAL,
                capturing = false,
                captureRequest = null,
                duplicate = null,
                lastCaptured = null,
                error = null,
            )
        }
    }

    /** 重听当前引导（不重新采集、不查云端）。 */
    fun replayGuidance() {
        val text = _uiState.value.guidance ?: _uiState.value.frameHint ?: return
        voiceGuide.speak(text)
    }

    /** 相机权限被拒：提示去系统设置允许，退出采集态并语音说明。 */
    fun onCameraPermissionDenied() {
        val message = "需要相机权限才能自动拍照，请在系统设置中允许后重试"
        resetCaptureTracking()
        _uiState.value = _uiState.value.copy(
            captureMode = false,
            capturing = false,
            captureRequest = null,
            duplicate = null,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            guidance = null,
            error = message,
        )
        voiceGuide.speak(message)
    }

    /** 相机启动失败（无后摄/被占用）：退出采集态并提示。 */
    fun onCameraUnavailable() {
        val message = "相机启动失败，请重试或手动填写"
        resetCaptureTracking()
        _uiState.value = _uiState.value.copy(
            captureMode = false,
            capturing = false,
            captureRequest = null,
            duplicate = null,
            frameHint = null,
            frameTone = FrameTone.NEUTRAL,
            guidance = null,
            error = message,
        )
        voiceGuide.speak(message)
    }

    /**
     * 开始识别已拍的面：一次上传全部图片（含条形码面），成功只预填候选，仍须人工确认。
     * 失败大字提示 + 语音说明，不阻塞手动填写；已拍照片保留，方便直接「重新识别」。
     */
    fun recognizeCaptured() {
        val images = _uiState.value.capturedImages
        if (images.isEmpty()) {
            update { copy(error = "请先拍至少 1 面照片") }
            return
        }
        _uiState.value = _uiState.value.copy(recognizing = true, error = null, recognitionHint = null)
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByImage(images)
                applyCandidate(candidate)
                val donePrompt = "信息已经填好，请核对药名和有效期"
                update {
                    copy(
                        recognizing = false,
                        captureMode = false,
                        capturedFaces = emptyList(),
                        currentFace = MedicineFace.FRONT,
                        guidance = donePrompt,
                        recognitionHint = "已分析 ${images.size} 张照片，请核对下面信息",
                    )
                }
                voiceGuide.speak(donePrompt)
            } catch (e: AiRecognitionException) {
                val message = e.message ?: "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message) }
                voiceGuide.speak(message)
            } catch (e: DeviceNotBoundException) {
                val message = e.message ?: "设备未绑定，请让家人重新绑定"
                update { copy(recognizing = false, error = message, needsPairing = true) }
            } catch (e: Exception) {
                val message = "识别失败，请重试或手动填写"
                update { copy(recognizing = false, error = message) }
                voiceGuide.speak(message)
            }
        }
    }

    /** 人工确认入库：1 批次 + 1 板上报云端，成功后引导写标签。 */
    fun confirmAndSave() {
        val s = _uiState.value
        if (s.name.isBlank()) {
            update { copy(error = "药品名称不能为空，请重新录入") }
            return
        }
        _uiState.value = s.copy(saving = true, error = null)
        viewModelScope.launch {
            _uiState.value = try {
                val saved = registerMedicine(
                    candidate = s.aiCandidate ?: MedicineCandidate(),
                    confirmedName = s.name,
                    confirmedProductionDate = s.productionDate.ifBlank { null },
                    confirmedExpiryDate = s.expiryDate.ifBlank { null },
                )
                _uiState.value.copy(
                    saving = false,
                    savedMedicine = saved.medicine,
                    savedPackId = saved.packId,
                )
            } catch (e: DeviceNotBoundException) {
                _uiState.value.copy(
                    saving = false,
                    error = e.message ?: "设备未绑定，请让家人重新绑定",
                    needsPairing = true,
                )
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(saving = false, error = e.message ?: "网络异常，请重试")
            } catch (e: Exception) {
                _uiState.value.copy(saving = false, error = "网络异常，请重试")
            }
        }
    }

    /** 进入等待写标签状态：下一次 NFC 事件由页面转成写 UID + 绑定。 */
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

    /** NFC 写入结果回调：写成功才继续把 UID 绑定到实物板。 */
    fun onTagWritten(tagUid: String, written: Boolean) {
        if (!written) {
            update { copy(awaitingTagWrite = false, tagWriteError = "标签写入失败，请换个标签或重试") }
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
            } catch (e: DeviceNotBoundException) {
                _uiState.value.copy(
                    bindingTag = false,
                    tagWriteError = e.message ?: "设备未绑定，请让家人重新绑定",
                    needsPairing = true,
                )
            } catch (e: Exception) {
                _uiState.value.copy(
                    bindingTag = false,
                    tagWriteError = "标签已写入，但同步后台失败，请重试",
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

    /** 重新配对成功后清除引导标记，避免再次被拉回配对页。 */
    fun clearPairingRequired() = update {
        copy(needsPairing = false, error = null, tagWriteError = null)
    }

    override fun onCleared() {
        voiceGuide.stop()
        super.onCleared()
    }

    private fun resetCaptureTracking() {
        judge.reset()
        sampler.reset()
        resetIssueTracking()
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

    private fun frameHintFor(issue: FrameIssue?): String = when (issue) {
        null -> "很好，保持不动…"
        FrameIssue.TOO_DARK -> "这里有点暗，请移到亮一点的地方"
        FrameIssue.TOO_BRIGHT -> "反光太强，请避开强光"
        FrameIssue.MOVING -> "请拿稳手机，不要晃动"
        FrameIssue.BLURRY -> "画面有点糊，请拿稳或靠近一点"
        FrameIssue.TOO_PLAIN -> "框里太空白，请把药盒放进框里"
        FrameIssue.NO_TEXT -> "请把药盒有字的一面朝上，放进框里"
    }

    private fun facePrompt(face: MedicineFace, capturedCount: Int): String = when {
        face == MedicineFace.FRONT && capturedCount == 0 ->
            "请把药盒的正面放进框里，拿稳一点，会自动拍照"

        capturedCount == face.order ->
            "第 $capturedCount 面拍好了，请翻到${face.label}，放进框里"

        else -> "请把药盒的${face.label}放进框里，会自动拍照"
    }

    private fun duplicatePrompt(matches: MedicineFace): String =
        "这一面和刚才拍的第 ${matches.order + 1} 面很像，可能已经拍过了，" +
            "请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"

    private fun update(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block()
    }

    companion object {
        /** 药盒六面：最多拍 6 张；其中某面为条形码/追溯码。 */
        val MAX_CAPTURE_IMAGES: Int = MedicineFace.entries.size

        /** 同一取景问题连续出现多少帧才语音提醒（约 2×200ms）。 */
        const val ISSUE_SPEAK_SAMPLES = 2
    }
}
