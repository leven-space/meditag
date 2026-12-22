package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint

/**
 * 主体动态框生命周期：
 * - [SEARCHING] 尚无可靠主体（展示静态引导框）；
 * - [LOCKED] 已建立追踪但稳定时长/质量还不足（框跟随但用堇紫虚线等「追踪中」样式）；
 * - [STABLE] 连续可靠追踪，可作为采集/抓帧的稳定依据；
 * - [LOST] 超过超时时间未跟上，提示重新对准或点按主体。
 */
enum class SubjectTrackState { SEARCHING, LOCKED, STABLE, LOST }

/** 种子/纠偏来源，决定优先级与埋点。 */
enum class TrackSource {
    /** 进入相机时的静态引导框默认种子。 */
    GUIDE,

    /** 老人点按画面指定主体。 */
    TAP,

    /** 实时读到的条码角点外扩成的种子（码在药盒/药板上）。 */
    BARCODE,

    /** 固定俯拍台背景差分/轮廓得到的运动主体种子。 */
    MOTION,

    /** 光流/RANSAC 逐帧跟踪结果。 */
    FLOW,

    /** 丢失后重捕。 */
    REACQUIRE,
}

/** 归一化轴对齐矩形（相对 PreviewView 视口，0..1；允许短暂越界以表达部分出画）。 */
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    val isValid: Boolean
        get() = width > MIN_SIZE && height > MIN_SIZE &&
            left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

    /** 裁到 [0,1] 视口内；完全在外时返回 null。 */
    fun clampedOrNull(): NormRect? {
        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(0f, 1f)
        val b = bottom.coerceIn(0f, 1f)
        if (r - l <= 0f || b - t <= 0f) return null
        return NormRect(l, t, r, b)
    }

    companion object {
        const val MIN_SIZE = 1e-4f
    }
}

/** 一帧追踪器原始观测（坐标由 app 层变换到视口归一化空间后再进入 domain）。 */
data class TrackObservation(
    val corners: List<NormPoint>,
    val confidence: Float,
    val inlierRatio: Float,
    val source: TrackSource,
    val atMs: Long,
)

/** 平滑后的主体状态，供 Overlay 直接绘制、供采集门控读取。 */
data class TrackedSubject(
    val state: SubjectTrackState,
    val rect: NormRect,
    val corners: List<NormPoint>,
    val confidence: Float,
    val source: TrackSource,
    val updatedAtMs: Long,
)

/** 一次播种请求。 */
data class TrackSeed(
    val rect: NormRect,
    val source: TrackSource,
    val atMs: Long,
)
