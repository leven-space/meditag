package com.meditag.domain.capture

import com.meditag.domain.model.MedicineFace

/** 视频引导录制阶段。 */
enum class VideoPhase {
    /** 正面朝上：先听引导/摆好药盒（4 秒准备），最后停稳 3 秒倒计时。 */
    HOLD_FRONT,
    /** 慢慢向右转一圈（360°），9 秒。 */
    ROTATE,
    /** 翻到背面：先翻面（3 秒准备），最后停稳 3 秒倒计时。 */
    HOLD_BACK,
    /** 录制结束，正在停止录像/抽帧/识别。 */
    FINISHING,
}

/** 视频中抽取的一帧：相对视频开始的时间、对应药盒面（存储分类用）与提示词标签。 */
data class VideoFrameSpec(
    val atMs: Long,
    val face: MedicineFace,
    val label: String,
)

/**
 * 药盒 360° 视频引导与抽帧计划（纯 JVM，可单测）。
 *
 * 节奏按老人操作与语音时长校准：
 * - 正面：7 秒 = 4 秒准备（听清「正面朝上放进框里，停 3 秒」并摆好药盒）+ 3 秒停稳倒计时；
 * - 旋转：9 秒（听清「慢慢向右转一圈」后仍有 7 秒以上慢慢转满 360°，中段提醒一次）；
 * - 背面：6 秒 = 3 秒翻面准备 + 3 秒停稳倒计时；共 22 秒自动结束。
 *
 * 抽 6 帧（与照片上限、存储上限一致）：正面停留 1 帧 + 旋转 4 帧 + 背面停留 1 帧。
 */
object VideoCapturePlan {
    const val HOLD_FRONT_MS = 7_000L
    const val ROTATE_MS = 9_000L
    const val HOLD_BACK_MS = 6_000L
    const val TOTAL_MS = HOLD_FRONT_MS + ROTATE_MS + HOLD_BACK_MS
    const val ROTATE_MIDPOINT_MS = HOLD_FRONT_MS + ROTATE_MS / 2

    /** 两个停顿阶段最后 3 秒是「停 3 秒」倒计时，之前为准备时间（听语音/摆放/翻面）。 */
    const val HOLD_STOP_MS = 3_000L

    /** 少于该时长视为没录到内容，直接提示重录。 */
    const val MIN_VIDEO_MS = 1_500L

    /** 一次识别最多抽 6 帧。 */
    const val MAX_FRAMES = 6

    /** 完整 22 秒视频的抽帧计划。 */
    val DEFAULT_FRAMES: List<VideoFrameSpec> = listOf(
        VideoFrameSpec(6_200L, MedicineFace.FRONT, "正面停留"),
        VideoFrameSpec(9_000L, MedicineFace.RIGHT, "旋转中（约 80°）"),
        VideoFrameSpec(11_000L, MedicineFace.BACK, "旋转中（约 160°）"),
        VideoFrameSpec(13_000L, MedicineFace.LEFT, "旋转中（约 240°）"),
        VideoFrameSpec(15_000L, MedicineFace.FRONT, "旋转中（约 320°）"),
        VideoFrameSpec(21_200L, MedicineFace.BACK, "背面停留"),
    )

    fun phaseAt(elapsedMs: Long): VideoPhase = when {
        elapsedMs < HOLD_FRONT_MS -> VideoPhase.HOLD_FRONT
        elapsedMs < HOLD_FRONT_MS + ROTATE_MS -> VideoPhase.ROTATE
        elapsedMs < TOTAL_MS -> VideoPhase.HOLD_BACK
        else -> VideoPhase.FINISHING
    }

    fun phaseStartMs(phase: VideoPhase): Long = when (phase) {
        VideoPhase.HOLD_FRONT -> 0L
        VideoPhase.ROTATE -> HOLD_FRONT_MS
        VideoPhase.HOLD_BACK -> HOLD_FRONT_MS + ROTATE_MS
        VideoPhase.FINISHING -> TOTAL_MS
    }

    fun phaseDurationMs(phase: VideoPhase): Long = when (phase) {
        VideoPhase.HOLD_FRONT -> HOLD_FRONT_MS
        VideoPhase.ROTATE -> ROTATE_MS
        VideoPhase.HOLD_BACK -> HOLD_BACK_MS
        VideoPhase.FINISHING -> 0L
    }

    /** 当前阶段剩余毫秒（FINISHING 为 0）。 */
    fun phaseRemainingMs(elapsedMs: Long): Long {
        val phase = phaseAt(elapsedMs)
        if (phase == VideoPhase.FINISHING) return 0L
        val end = phaseStartMs(phase) + phaseDurationMs(phase)
        return (end - elapsedMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    /** 当前阶段进度 0..1。 */
    fun phaseProgress(elapsedMs: Long): Float {
        val phase = phaseAt(elapsedMs)
        if (phase == VideoPhase.FINISHING) return 1f
        val duration = phaseDurationMs(phase)
        if (duration <= 0L) return 1f
        val elapsedInPhase = (elapsedMs - phaseStartMs(phase)).coerceIn(0L, duration)
        return elapsedInPhase.toFloat() / duration
    }

    /**
     * 停顿阶段是否已进入最后 3 秒「停住倒计时」窗口；准备时间返回 false。
     * 旋转/收尾阶段返回 false。
     */
    fun inHoldStopWindow(elapsedMs: Long): Boolean {
        val phase = phaseAt(elapsedMs)
        if (phase != VideoPhase.HOLD_FRONT && phase != VideoPhase.HOLD_BACK) return false
        return phaseRemainingMs(elapsedMs) <= HOLD_STOP_MS
    }

    /**
     * 按视频实际时长选择抽帧时间点：
     * - 完整视频用 [DEFAULT_FRAMES]；
     * - 提前完成时只保留落在视频时长内的计划帧；不足 2 帧则按时长均匀补帧；
     * - 时长不足 [MIN_VIDEO_MS] 返回空列表（提示重录）。
     */
    fun sampleFrames(durationMs: Long): List<VideoFrameSpec> {
        if (durationMs < MIN_VIDEO_MS) return emptyList()
        val usableEnd = durationMs - FRAME_END_MARGIN_MS
        val planned = DEFAULT_FRAMES.filter { it.atMs <= usableEnd }
        if (planned.size >= 2) return planned
        val count = (durationMs / FALLBACK_FRAME_INTERVAL_MS).toInt().coerceIn(1, MAX_FRAMES)
        return (1..count).map { index ->
            val atMs = durationMs * index / (count + 1)
            VideoFrameSpec(atMs, MedicineFace.FRONT, "视频画面 $index")
        }
    }

    /** 抽帧时间不能贴到视频最后一刻，避免解码器取不到帧。 */
    private const val FRAME_END_MARGIN_MS = 150L
    private const val FALLBACK_FRAME_INTERVAL_MS = 1_500L
}
