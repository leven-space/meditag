package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint

/**
 * 追踪框平滑：对角点做指数滑动平均（EMA），抑制光流/RANSAC 逐帧抖动。
 *
 * 角点顺序固定为 TL/TR/BR/BL 且数量始终为 4；一旦观测点数变化或调用 [reset]，
 * 下一次 [smooth] 直接吸附到新观测（避免跨形状插值出怪框）。
 *
 * @param alpha 新观测权重，越大越跟手、越小越稳（典型 0.45~0.6）。
 */
class CornerEmaSmoother(private val alpha: Float = DEFAULT_ALPHA) {

    private var previous: List<NormPoint>? = null

    fun reset() {
        previous = null
    }

    val hasState: Boolean get() = previous != null

    fun smooth(rawCorners: List<NormPoint>): List<NormPoint> {
        val prev = previous
        val out = if (prev == null || prev.size != rawCorners.size || rawCorners.size != CORNER_COUNT) {
            rawCorners
        } else {
            rawCorners.mapIndexed { i, p ->
                val q = prev[i]
                NormPoint(
                    x = q.x + alpha * (p.x - q.x),
                    y = q.y + alpha * (p.y - q.y),
                )
            }
        }
        previous = out
        return out
    }

    companion object {
        const val CORNER_COUNT = 4
        const val DEFAULT_ALPHA = 0.55f
    }
}

/** 矩形 EMA（种子切换、条码纠偏等只有轴对齐矩形的场景）。 */
class RectEmaSmoother(private val alpha: Float = 0.5f) {

    private var previous: NormRect? = null

    fun reset() {
        previous = null
    }

    fun smooth(raw: NormRect): NormRect {
        val p = previous ?: run {
            previous = raw
            return raw
        }
        val out = NormRect(
            left = p.left + alpha * (raw.left - p.left),
            top = p.top + alpha * (raw.top - p.top),
            right = p.right + alpha * (raw.right - p.right),
            bottom = p.bottom + alpha * (raw.bottom - p.bottom),
        )
        previous = out
        return out
    }
}

/**
 * 追踪状态机：把逐帧质量信号映射成 [SubjectTrackState]，带驻留/超时迟滞，避免框颜色与文案闪烁。
 *
 * - 连续 [stableHoldMs] 拿到高质量观测才从 [SubjectTrackState.LOCKED] 升为 [SubjectTrackState.STABLE]；
 * - 弱观测/缺帧在 [lostTimeoutMs] 内保持原状态（容忍瞬时遮挡/模糊），超时才判 [SubjectTrackState.LOST]；
 * - 任何高质量观测都会把 LOST/SEARCHING 拉回 LOCKED（重捕）。
 */
class SubjectStatePolicy(
    private val stableHoldMs: Long = DEFAULT_STABLE_HOLD_MS,
    private val lostTimeoutMs: Long = DEFAULT_LOST_TIMEOUT_MS,
    private val goodConfidenceThreshold: Float = DEFAULT_GOOD_CONFIDENCE,
) {
    var state: SubjectTrackState = SubjectTrackState.SEARCHING
        private set

    private var goodSinceMs: Long? = null
    private var lastGoodMs: Long? = null

    /** 播种/重置：回到 SEARCHING，等待第一帧高质量观测。 */
    fun reset() {
        state = SubjectTrackState.SEARCHING
        goodSinceMs = null
        lastGoodMs = null
    }

    /** 收到一帧可靠追踪结果。[confidence] 为 0..1 的综合质量（内点率等）。 */
    fun onGoodObservation(confidence: Float, nowMs: Long): SubjectTrackState {
        if (!confidence.isFinite() || confidence < goodConfidenceThreshold) {
            return onWeakObservation(nowMs)
        }
        lastGoodMs = nowMs
        val since = goodSinceMs
        if (since == null) {
            goodSinceMs = nowMs
            state = SubjectTrackState.LOCKED
        } else if (nowMs - since >= stableHoldMs) {
            state = SubjectTrackState.STABLE
        } else if (state == SubjectTrackState.SEARCHING || state == SubjectTrackState.LOST) {
            state = SubjectTrackState.LOCKED
        }
        return state
    }

    /** 追踪器本帧给了结果但质量差（内点太少/尺度异常）；在超时窗内维持现状。 */
    fun onWeakObservation(nowMs: Long): SubjectTrackState {
        goodSinceMs = null
        expireIfNeeded(nowMs)
        return state
    }

    /** 本帧没有任何观测（节流跳帧不算缺失，调用方只在真正尝试且失败时调用）。 */
    fun onMissing(nowMs: Long): SubjectTrackState {
        goodSinceMs = null
        expireIfNeeded(nowMs)
        return state
    }

    private fun expireIfNeeded(nowMs: Long) {
        val last = lastGoodMs
        if (last == null) {
            // 从未锁定：保持 SEARCHING（不显示 LOST 警告，避免进入相机就报丢失）。
            if (state == SubjectTrackState.LOCKED || state == SubjectTrackState.STABLE) {
                state = SubjectTrackState.LOST
            }
            return
        }
        if (nowMs - last > lostTimeoutMs && state != SubjectTrackState.SEARCHING) {
            state = SubjectTrackState.LOST
        }
    }

    companion object {
        const val DEFAULT_STABLE_HOLD_MS = 350L
        const val DEFAULT_LOST_TIMEOUT_MS = 500L
        const val DEFAULT_GOOD_CONFIDENCE = 0.45f
    }
}
