package com.meditag.presentation

import com.meditag.domain.capture.AutoCaptureJudge
import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.RealtimeGuidance
import com.meditag.domain.capture.RealtimeGuidanceEngine
import com.meditag.domain.capture.RealtimeTarget
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.domain.model.MedicineCandidate
import com.meditag.presentation.EntryViewModel.CapturedPhoto
import com.meditag.presentation.EntryViewModel.UiState
import com.meditag.presentation.speech.GuidanceSpeech
import com.meditag.presentation.speech.VoiceGuide

/**
 * 视频引导采集状态机（独立协作对象）：
 * 录制会话的开始/节拍/收尾/抽帧回调、取景质量问题判定与防打扰语音、
 * 以及 [RealtimeGuidanceEngine] 实时识别引导的接线全部内聚在此，不掺杂最终识别/问答/入库逻辑。
 *
 * 引导以「实时识别到的字段」驱动（找药名 → 找有效期 → 集齐自动收尾），
 * [VideoCapturePlan] 的固定阶段仅保留为倒计时/抽帧锚点与无 AI 结果时的兜底节奏。
 */
internal class CaptureController(
    private val voiceGuide: VoiceGuide,
    private val readState: () -> UiState,
    private val writeState: (UiState) -> Unit,
    private val onFramesReady: () -> Unit,
) {
    private val judge = AutoCaptureJudge()
    private val guidanceEngine = RealtimeGuidanceEngine()

    /** 语音防打扰：同一问题连续出现 2 帧才播报一次，换问题/恢复正常后复位。 */
    private var spokenIssue: FrameIssue? = null
    private var pendingIssue: FrameIssue? = null
    private var pendingIssueSamples = 0

    /** 旋转阶段中段提醒只播一次。 */
    private var rotateMidpointSpoken = false

    /** 最近一次已语音播报的引导目标，目标不变不重复打扰老人。 */
    private var spokenTarget: RealtimeTarget? = null

    /** 进入视频引导录制：启动实时识别引擎与会话状态；具体节奏由识别结果与 30s 上限共同决定。 */
    fun start() {
        resetIssueTracking()
        rotateMidpointSpoken = false
        spokenTarget = RealtimeTarget.LOOK_NAME
        val realtime = guidanceEngine.start()
        val state = readState()
        val prompt = GuidanceSpeech.VIDEO_INTRO
        writeState(
            state.copy(
                captureMode = true,
                videoRecording = true,
                videoPhase = VideoPhase.HOLD_FRONT,
                videoAttempt = state.videoAttempt + 1,
                phaseProgress = 0f,
                phaseRemainingMs = VideoCapturePlan.HOLD_FRONT_MS,
                videoElapsedMs = 0L,
                realtime = realtime,
                capturedPhotos = emptyList(),
                recognitionPhotos = emptyList(),
                guidance = prompt,
                frameHint = targetGuidance(RealtimeTarget.LOOK_NAME),
                frameTone = FrameTone.NEUTRAL,
                showInstruction = false,
                showRecognitionResult = false,
                savedDrug = null,
                savedPack = null,
                boardCount = 1,
                preparingTag = false,
                writingBoardId = null,
                awaitingTagWrite = false,
                bindingTag = false,
                tagWriteMessage = null,
                tagWriteError = null,
                error = null,
                recognitionHint = null,
                recognizing = false,
            ),
        )
        voiceGuide.speak(prompt)
    }

    /**
     * 取景器每 100ms 回传录制已进行时长（毫秒）：
     * - 驱动保留的阶段/倒计时状态（供 UI 弱化展示与抽帧锚点）；
     * - 驱动实时引导引擎的 READY 稳定判定，集齐字段后自动收尾；
     * - 到达 [RealtimeGuidanceEngine.SESSION_LIMIT_MS] 硬上限也强制收尾走权威识别兜底。
     *
     * 机械的阶段切换语音已移除：引导语改由实时识别目标与画面质量驱动，避免老人操作来不及。
     */
    fun onTick(elapsedMs: Long) {
        val state = readState()
        if (!state.captureMode || !state.videoRecording) return
        if (elapsedMs >= RealtimeGuidanceEngine.SESSION_LIMIT_MS) {
            finish()
            return
        }
        val realtime = guidanceEngine.onTick(elapsedMs)
        if (realtime.autoFinishRequested) {
            finish()
            return
        }
        // 固定时间线在 22s 处会给出 FINISHING，但录制仍可能因等待实时识别而继续到 30s 硬上限；
        // 真正的 FINISHING 只能由 finish() 写入，故这里把越界节拍钳制回背面停留阶段。
        val phase = VideoCapturePlan.phaseAt(elapsedMs)
            .takeUnless { it == VideoPhase.FINISHING }
            ?: VideoPhase.HOLD_BACK
        writeState(
            state.copy(
                videoPhase = phase,
                phaseProgress = VideoCapturePlan.phaseProgress(elapsedMs).coerceAtMost(1f),
                phaseRemainingMs = VideoCapturePlan.phaseRemainingMs(elapsedMs),
                videoElapsedMs = elapsedMs,
                realtime = realtime,
            ),
        )
    }

    /** 提前完成、集齐自动完成或到达会话上限：请求取景器停止录像并抽帧，期间显示「正在处理视频…」。 */
    fun finish() {
        val state = readState()
        if (!state.captureMode || !state.videoRecording) return
        resetIssueTracking()
        val realtime = guidanceEngine.stop()
        val prompt = GuidanceSpeech.VIDEO_FINISHED
        writeState(
            state.copy(
                videoRecording = false,
                videoPhase = VideoPhase.FINISHING,
                phaseProgress = 1f,
                phaseRemainingMs = 0L,
                realtime = realtime,
                frameHint = "正在处理视频…",
                frameTone = FrameTone.GOOD,
                guidance = prompt,
            ),
        )
        voiceGuide.speak(prompt)
    }

    /**
     * 取景器停止录像并抽帧完成后的回调：
     * 空帧/视频过短退出录制并提示重录；有帧则退出录制态、保留画面并交给宿主进入识别。
     */
    fun onFramesReady(frames: List<CapturedPhoto>) {
        val state = readState()
        if (!state.captureMode) return
        if (frames.isEmpty()) {
            resetIssueTracking()
            val message = GuidanceSpeech.VIDEO_EMPTY
            writeState(state.exitedCapture(guidance = message, error = "视频太短或读取失败，请重新录一次"))
            voiceGuide.speak(message)
            return
        }
        writeState(
            state.exitedCapture(guidance = null, error = null)
                .copy(capturedPhotos = frames.take(EntryViewModel.MAX_CAPTURE_IMAGES)),
        )
        onFramesReady()
    }

    /** 录像启动失败或录制中异常：退出录制态并给出可读错误与语音。 */
    fun onFailed() {
        val state = readState()
        if (!state.captureMode) return
        val message = "录像失败，请重试"
        resetIssueTracking()
        writeState(state.exitedCapture(guidance = message, error = message))
        voiceGuide.speak(message)
    }

    /**
     * 取景器每约 200ms 回传一帧端侧质量样本：更新引擎质量门控与实时画面提示/语音提醒。
     * 旋转阶段忽略「晃动」的可见提示与播报，避免打断转动；是否适合送帧由引擎按原始质量判定。
     */
    fun onSample(sample: FrameSample) {
        val state = readState()
        if (!state.captureMode || state.recognizing || !state.videoRecording) return
        if (state.videoPhase == VideoPhase.FINISHING) return

        val engineState = guidanceEngine.onQuality(sample)
        val issue = judge.issueOf(sample)
        val visibleIssue = if (state.videoPhase == VideoPhase.ROTATE && issue == FrameIssue.MOVING) null else issue
        val hint = if (visibleIssue == null) {
            targetGuidance(engineState.target)
        } else {
            GuidanceSpeech.issue(visibleIssue)
        }
        val tone = when {
            visibleIssue != null -> FrameTone.WARN
            engineState.target == RealtimeTarget.READY -> FrameTone.GOOD
            else -> FrameTone.NEUTRAL
        }
        if (state.frameHint != hint || state.frameTone != tone || state.realtime != engineState) {
            writeState(state.copy(frameHint = hint, frameTone = tone, realtime = engineState))
        }
        if (state.videoPhase == VideoPhase.ROTATE) {
            resetIssueTracking()
        } else {
            speakIssueIfSettled(visibleIssue)
        }
    }

    /**
     * 相机分析线程每帧调用：由引擎门控判断当前质量/节流/次数是否适合送一帧实时识别。
     * 返回 true 时引擎已占用在途名额，调用方必须编码该帧并回调 [onRealtimeCandidate]
     * 或 [onRealtimeFrameFailed]；编码失败也要调 [onRealtimeFrameFailed] 释放名额。
     */
    fun shouldGrabRealtimeFrame(sample: FrameSample): Boolean {
        val state = readState()
        if (!state.captureMode || !state.videoRecording ||
            state.videoPhase == VideoPhase.FINISHING || state.recognizing
        ) {
            return false
        }
        return guidanceEngine.shouldGrabAndReserve(sample, state.videoElapsedMs)
    }

    /** 实时识别返回候选：更新引导目标与文案，目标迁移时语音提醒一次；候选字段由 ViewModel 预填表单。 */
    fun onRealtimeCandidate(candidate: MedicineCandidate) {
        val state = readState()
        // 已请求收尾（停止录像/抽帧中）后迟到的候选不再更新引导，避免与收尾提示抢语音
        if (!state.captureMode || !state.videoRecording) return
        val realtime = guidanceEngine.onCandidate(candidate, state.videoElapsedMs)
        val targetChanged = realtime.target != spokenTarget
        val hint = targetGuidance(realtime.target)
        writeState(
            state.copy(
                realtime = realtime,
                frameHint = hint,
                frameTone = if (realtime.target == RealtimeTarget.READY) FrameTone.GOOD else FrameTone.NEUTRAL,
                guidance = hint,
            ),
        )
        if (targetChanged) {
            spokenTarget = realtime.target
            voiceGuide.speak(hint, interrupt = false)
        }
    }

    /** 实时识别请求失败或帧编码失败：释放名额，不打断录制，等待下一节流窗口。 */
    fun onRealtimeFrameFailed() {
        val state = readState()
        if (!state.captureMode) return
        writeState(state.copy(realtime = guidanceEngine.onRequestFailed()))
    }

    /** 取消本次录制：复位引擎与提示状态并退出录制态、清空已采集画面。 */
    fun cancel() {
        resetIssueTracking()
        rotateMidpointSpoken = false
        guidanceEngine.stop()
        writeState(readState().exitedCapture(guidance = null, error = null).copy(capturedPhotos = emptyList()))
    }

    /** 重听当前引导（不重新采集、不查云端）。 */
    fun replayGuidance() {
        val state = readState()
        val text = state.guidance ?: state.frameHint ?: return
        voiceGuide.speak(text)
    }

    /** 相机权限被拒：退出录制态并语音说明。 */
    fun onPermissionDenied() {
        val message = GuidanceSpeech.PERMISSION_DENIED
        resetIssueTracking()
        writeState(readState().exitedCapture(guidance = null, error = message))
        voiceGuide.speak(message)
    }

    /** 相机启动失败（无后摄/被占用）：退出录制态并提示。 */
    fun onUnavailable() {
        val message = GuidanceSpeech.CAMERA_UNAVAILABLE
        resetIssueTracking()
        writeState(readState().exitedCapture(guidance = null, error = message))
        voiceGuide.speak(message)
    }

    /** 实时识别目标对应的老人引导语：一句一意、说人话，不暴露模型/状态机概念。 */
    private fun targetGuidance(target: RealtimeTarget): String = when (target) {
        RealtimeTarget.LOOK_NAME -> "把药盒正面的药名，放进框里"
        RealtimeTarget.LOOK_EXPIRY -> "药名看到了，再把有效期那面放进框里"
        RealtimeTarget.READY -> "信息齐了，正在完成"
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
        if (pendingIssueSamples >= EntryViewModel.ISSUE_SPEAK_SAMPLES) {
            spokenIssue = issue
            voiceGuide.speak(GuidanceSpeech.issue(issue))
        }
    }
}

/** 退出录制态的公共状态复位（阶段/进度/实时引导/提示归零），避免多处 copy 重复。 */
internal fun EntryViewModel.UiState.exitedCapture(guidance: String?, error: String?): UiState = copy(
    captureMode = false,
    videoRecording = false,
    videoPhase = VideoPhase.HOLD_FRONT,
    phaseProgress = 0f,
    phaseRemainingMs = 0L,
    videoElapsedMs = 0L,
    realtime = null,
    frameHint = null,
    frameTone = FrameTone.NEUTRAL,
    guidance = guidance,
    error = error,
)
