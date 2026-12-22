package com.meditag.domain.capture

import com.meditag.domain.model.MedicineCandidate

/**
 * 实时识别引导目标（面向老人的引导语义，不含任何技术术语）。
 */
enum class RealtimeTarget {
    /** 还没看到药名：引导把药盒正面（药名面）对准取景框。 */
    LOOK_NAME,

    /** 已看到药名但缺有效期：引导翻转到有效期/批号面。 */
    LOOK_EXPIRY,

    /** 药名与有效期都已识别到：稳定片刻后自动收尾。 */
    READY,
}

/**
 * 录制中实时识别引导状态（不可变快照，供 UI 直接渲染）。
 *
 * 所有时间均为「本次录制会话内毫秒」（从 0 开始），由调用方把相机/节拍时钟换算后传入，
 * 保证纯 JVM 可单测、不依赖 Android 时钟。
 */
data class RealtimeGuidance(
    val active: Boolean = false,
    val target: RealtimeTarget = RealtimeTarget.LOOK_NAME,
    /** 已有一帧送审、正在等待模型返回。 */
    val inflight: Boolean = false,
    /** 本次会话已送审次数。 */
    val attempts: Int = 0,
    val nameFound: Boolean = false,
    val expiryFound: Boolean = false,
    /** 最近一次端侧质量问题（过暗/模糊/晃动等）；null 表示画面质量可送审或无帧。 */
    val issue: FrameIssue? = null,
    /** 药名+效期集齐并稳定足够时长后置位一次，CaptureController 据此自动收尾。 */
    val autoFinishRequested: Boolean = false,
)

/**
 * 智能阶段式实时识别决策引擎（纯 Kotlin，可单测）。
 *
 * 职责边界：只做「什么时候该送一帧、当前该引导用户做什么、是否可以自动完成」的决策；
 * 不直接发起网络请求（由 presentation 层调用 RecognizeMedicine），也不碰相机与 UI。
 *
 * 门控策略（保守、省流量、避免无效请求）：
 * - 录制开始先预热 [WARMUP_MS]，等老人把药盒放进框；
 * - 端侧质量必须通过 [AutoCaptureJudge]（太暗/太糊/晃动不送）；
 * - 两次送帧至少间隔 [MIN_INTERVAL_MS]，单次会话最多 [MAX_ATTEMPTS] 次；
 * - 同一时刻只允许一个在途请求（[RealtimeGuidance.inflight]）；
 * - 药名+效期集齐后进入 [RealtimeTarget.READY]，稳定 [READY_STABLE_MS] 后请求自动收尾；
 * - 会话硬上限 [SESSION_LIMIT_MS]，到点由 CaptureController 走原有收尾/抽帧/权威识别链路。
 */
class RealtimeGuidanceEngine(
    private val judge: AutoCaptureJudge = AutoCaptureJudge(),
) {
    private var stateValue = RealtimeGuidance()

    /** 当前快照（不可变）。 */
    val state: RealtimeGuidance get() = stateValue

    /** 本次请求的起始会话时间，用于送帧节流。 */
    private var lastRequestAtMs = 0L

    /** 进入 READY 的会话时间；0 表示尚未 READY。 */
    private var readySinceMs = 0L

    /** 开始一次录制会话：清空上一轮全部状态。 */
    @Synchronized
    fun start(): RealtimeGuidance {
        lastRequestAtMs = 0L
        readySinceMs = 0L
        stateValue = RealtimeGuidance(active = true)
        return stateValue
    }

    /** 结束/取消会话（收尾、取消、离开录制态时调用）。 */
    @Synchronized
    fun stop(): RealtimeGuidance {
        stateValue = stateValue.copy(active = false, inflight = false)
        return stateValue
    }

    /**
     * 喂入一帧端侧质量样本，更新当前画面问题（不改变送帧节流状态）。
     * 由相机分析线程与主线程共同调用，方法加锁保证状态一致。
     */
    @Synchronized
    fun onQuality(sample: FrameSample): RealtimeGuidance {
        if (!stateValue.active) return stateValue
        stateValue = stateValue.copy(issue = judge.issueOf(sample))
        return stateValue
    }

    /**
     * 判断当前样本是否值得立刻送审一帧；返回 true 时同步占用一个在途名额
     * （调用方随后必须发起请求，并以 [onCandidate] / [onRequestFailed] 释放）。
     */
    @Synchronized
    fun shouldGrabAndReserve(sample: FrameSample, nowMs: Long): Boolean {
        val s = stateValue
        if (!s.active || s.inflight || s.autoFinishRequested) return false
        if (s.attempts >= MAX_ATTEMPTS || s.target == RealtimeTarget.READY) return false
        if (nowMs < WARMUP_MS) return false
        if (s.attempts > 0 && nowMs - lastRequestAtMs < MIN_INTERVAL_MS) return false
        val issue = judge.issueOf(sample)
        if (issue != null) {
            stateValue = s.copy(issue = issue)
            return false
        }
        lastRequestAtMs = nowMs
        stateValue = s.copy(
            inflight = true,
            attempts = s.attempts + 1,
            issue = null,
        )
        return true
    }

    /** 实时识别返回候选：累计已找到的关键字段并迁移引导目标；空字段不覆盖已有结果。 */
    @Synchronized
    fun onCandidate(candidate: MedicineCandidate, nowMs: Long): RealtimeGuidance {
        val s = stateValue
        if (!s.active) return s
        val nameFound = s.nameFound || !candidate.name.isNullOrBlank()
        val expiryFound = s.expiryFound || !candidate.expiryDate.isNullOrBlank()
        val target = when {
            nameFound && expiryFound -> RealtimeTarget.READY
            nameFound -> RealtimeTarget.LOOK_EXPIRY
            else -> RealtimeTarget.LOOK_NAME
        }
        if (target == RealtimeTarget.READY && readySinceMs == 0L) {
            readySinceMs = nowMs
        }
        stateValue = s.copy(
            inflight = false,
            target = target,
            nameFound = nameFound,
            expiryFound = expiryFound,
            issue = null,
        )
        return stateValue
    }

    /** 实时识别失败（网络/限流/解析）：释放名额，等待下一节流窗口；不打断录制。 */
    @Synchronized
    fun onRequestFailed(): RealtimeGuidance {
        if (!stateValue.active) return stateValue
        stateValue = stateValue.copy(inflight = false)
        return stateValue
    }

    /**
     * 每 100ms 节拍调用：READY 稳定足够时长后一次性置位自动完成请求。
     * 返回最新快照；CaptureController 负责检查 [RealtimeGuidance.autoFinishRequested] 并收尾。
     */
    @Synchronized
    fun onTick(nowMs: Long): RealtimeGuidance {
        val s = stateValue
        if (!s.active || s.autoFinishRequested) return s
        if (s.target == RealtimeTarget.READY && readySinceMs > 0L &&
            nowMs - readySinceMs >= READY_STABLE_MS
        ) {
            stateValue = s.copy(autoFinishRequested = true)
        }
        return stateValue
    }

    companion object {
        /** 录制开始后的预热时间：先让老人听清引导并把药盒放进框。 */
        const val WARMUP_MS = 1_200L

        /** 两次实时送帧的最小间隔（控制模型调用频率与流量）。 */
        const val MIN_INTERVAL_MS = 3_000L

        /** 单次录制最多实时送审帧数。 */
        const val MAX_ATTEMPTS = 5

        /** 药名+效期集齐后需继续稳定的时长，避免候选抖动导致过早收尾。 */
        const val READY_STABLE_MS = 800L

        /** 单次录制会话硬上限：到点无论识别进度都收尾，走抽帧与权威识别兜底。 */
        const val SESSION_LIMIT_MS = 30_000L
    }
}
