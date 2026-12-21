package com.meditag.presentation

import com.meditag.domain.capture.AutoCaptureJudge
import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.capture.FrameSample
import com.meditag.domain.capture.VideoCapturePlan
import com.meditag.domain.capture.VideoPhase
import com.meditag.presentation.EntryViewModel.CapturedPhoto
import com.meditag.presentation.EntryViewModel.UiState
import com.meditag.presentation.speech.GuidanceSpeech
import com.meditag.presentation.speech.VoiceGuide

/**
 * 视频引导采集状态机（独立协作对象）：
 * 22 秒节奏（正面停稳 → 慢转一圈 → 背面停稳）的阶段推进、倒计时/进度、
 * 取景质量问题判定与防打扰语音提醒全部内聚在此，不掺杂识别/问答/入库逻辑。
 */
internal class CaptureController(
    private val voiceGuide: VoiceGuide,
    private val readState: () -> UiState,
    private val writeState: (UiState) -> Unit,
    private val onFramesReady: () -> Unit,
) {
    private val judge = AutoCaptureJudge()

    /** 语音防打扰：同一问题连续出现 2 帧才播报一次，换问题/恢复正常后复位。 */
    private var spokenIssue: FrameIssue? = null
    private var pendingIssue: FrameIssue? = null
    private var pendingIssueSamples = 0

    /** 旋转阶段中段提醒只播一次。 */
    private var rotateMidpointSpoken = false

    /** 进入视频引导录制：正面 4 秒准备 + 3 秒停稳 → 慢转 9 秒 → 背面 3 秒翻面 + 3 秒停稳，共 22 秒自动结束。 */
    fun start() {
        resetIssueTracking()
        rotateMidpointSpoken = false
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
                capturedPhotos = emptyList(),
                recognitionPhotos = emptyList(),
                guidance = prompt,
                frameHint = defaultFrameHint(VideoPhase.HOLD_FRONT),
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
     * 取景器每 100ms 回传录制已进行时长（毫秒），驱动阶段推进、倒计时/进度与语音引导。
     * 到达 22 秒自动请求收尾；阶段切换时播报新指令，旋转中段提醒一次。
     */
    fun onTick(elapsedMs: Long) {
        val state = readState()
        if (!state.captureMode || !state.videoRecording) return
        if (elapsedMs >= VideoCapturePlan.TOTAL_MS) {
            finish()
            return
        }
        val phase = VideoCapturePlan.phaseAt(elapsedMs)
        var next = state.copy(
            videoPhase = phase,
            phaseProgress = VideoCapturePlan.phaseProgress(elapsedMs),
            phaseRemainingMs = VideoCapturePlan.phaseRemainingMs(elapsedMs),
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
        writeState(next)
    }

    /** 提前完成或 22 秒到时：请求取景器停止录像并抽帧，期间显示「正在处理视频…」。 */
    fun finish() {
        val state = readState()
        if (!state.captureMode || !state.videoRecording) return
        resetIssueTracking()
        val prompt = GuidanceSpeech.VIDEO_FINISHED
        writeState(
            state.copy(
                videoRecording = false,
                videoPhase = VideoPhase.FINISHING,
                phaseProgress = 1f,
                phaseRemainingMs = 0L,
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
     * 取景器每约 200ms 回传一帧端侧质量样本：
     * 只用于实时画面提示与语音提醒（不再自动拍照）；旋转阶段忽略「晃动」且不播报问题，避免打断转动。
     */
    fun onSample(sample: FrameSample) {
        val state = readState()
        if (!state.captureMode || state.recognizing || !state.videoRecording) return
        if (state.videoPhase == VideoPhase.FINISHING) return

        val issue = judge.issueOf(sample)
        val visibleIssue = if (state.videoPhase == VideoPhase.ROTATE && issue == FrameIssue.MOVING) null else issue
        val hint = if (visibleIssue == null) defaultFrameHint(state.videoPhase) else GuidanceSpeech.issue(visibleIssue)
        val tone = when {
            visibleIssue != null -> FrameTone.WARN
            state.videoPhase == VideoPhase.ROTATE -> FrameTone.GOOD
            else -> FrameTone.NEUTRAL
        }
        if (state.frameHint != hint || state.frameTone != tone) {
            writeState(state.copy(frameHint = hint, frameTone = tone))
        }
        if (state.videoPhase == VideoPhase.ROTATE) {
            resetIssueTracking()
        } else {
            speakIssueIfSettled(visibleIssue)
        }
    }

    /** 取消本次录制：复位提示状态并退出录制态、清空已采集画面。 */
    fun cancel() {
        resetIssueTracking()
        rotateMidpointSpoken = false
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
        if (pendingIssueSamples >= EntryViewModel.ISSUE_SPEAK_SAMPLES) {
            spokenIssue = issue
            voiceGuide.speak(GuidanceSpeech.issue(issue))
        }
    }
}

/** 退出录制态的公共状态复位（阶段/进度/提示归零），避免多处 copy 重复。 */
internal fun EntryViewModel.UiState.exitedCapture(guidance: String?, error: String?): UiState = copy(
    captureMode = false,
    videoRecording = false,
    videoPhase = VideoPhase.HOLD_FRONT,
    phaseProgress = 0f,
    phaseRemainingMs = 0L,
    frameHint = null,
    frameTone = FrameTone.NEUTRAL,
    guidance = guidance,
    error = error,
)
