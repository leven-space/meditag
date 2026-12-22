package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint

/**
 * 主体种子策略（纯 JVM）：决定「追踪从哪个框开始」以及「新种子能否打断当前追踪」。
 *
 * 优先级（用户意图与强证据优先）：
 * 1. 点按 [TrackSource.TAP]：老人明确指认，任何状态立即重播种；
 * 2. 条码角点 [TrackSource.BARCODE]：码必在药盒/药板上，强证据，允许纠偏；
 * 3. 俯拍运动轮廓 [TrackSource.MOTION]：固定台场景的自动种子；
 * 4. 静态引导框 [TrackSource.GUIDE]：仅在尚无追踪时作为默认种子，不打断已锁定主体。
 */
object SubjectSeedPolicy {

    // 与 app 层 FrameRoi.RoiSpec / 采集 overlay 引导框保持一致（单一事实来源在 domain）。
    const val GUIDE_LEFT = 0.25f
    const val GUIDE_RIGHT = 0.75f
    const val GUIDE_TOP = 0.25f
    const val GUIDE_BOTTOM = 0.72f

    /** 点按种子的默认尺寸（相对视口）：覆盖常见药盒/药板，过大易纳入背景特征。 */
    const val TAP_WIDTH_FRACTION = 0.62f
    const val TAP_HEIGHT_FRACTION = 0.42f

    /** 条码细长框外扩成包装近似区域的倍率（纵向外扩更多）。 */
    const val BARCODE_EXPAND_X = 2.2f
    const val BARCODE_EXPAND_Y = 4.5f

    fun guideSeed(nowMs: Long): TrackSeed =
        TrackSeed(
            rect = NormRect(GUIDE_LEFT, GUIDE_TOP, GUIDE_RIGHT, GUIDE_BOTTOM),
            source = TrackSource.GUIDE,
            atMs = nowMs,
        )

    /** 以点按位置为中心构造种子，并裁进视口。 */
    fun tapSeed(x: Float, y: Float, nowMs: Long): TrackSeed {
        val cx = x.coerceIn(0f, 1f)
        val cy = y.coerceIn(0f, 1f)
        val halfW = TAP_WIDTH_FRACTION / 2f
        val halfH = TAP_HEIGHT_FRACTION / 2f
        val rect = NormRect(
            left = (cx - halfW).coerceIn(0f, 1f),
            top = (cy - halfH).coerceIn(0f, 1f),
            right = (cx + halfW).coerceIn(0f, 1f),
            bottom = (cy + halfH).coerceIn(0f, 1f),
        )
        return TrackSeed(rect, TrackSource.TAP, nowMs)
    }

    /**
     * 由条码角点构造种子：角点包围盒本身只是细条码，按宽/高分别外扩近似出包装正面。
     * 角点不足或包围盒无效时返回 null（调用方回退到其它种子）。
     */
    fun barcodeSeed(points: List<NormPoint>, nowMs: Long): TrackSeed? {
        val box = TrackGeometry.boundingRect(points) ?: return null
        if (!box.isValid) return null
        val expanded = TrackGeometry.expand(box, BARCODE_EXPAND_X, BARCODE_EXPAND_Y)
        val clamped = expanded.clampedOrNull() ?: return null
        return TrackSeed(clamped, TrackSource.BARCODE, nowMs)
    }

    fun motionSeed(rect: NormRect, nowMs: Long): TrackSeed? {
        val clamped = rect.clampedOrNull() ?: return null
        if (!TrackGeometry.hasPlausibleAspect(clamped)) return null
        return TrackSeed(clamped, TrackSource.MOTION, nowMs)
    }

    /**
     * 决定 [requested] 种子是否应被采用。
     *
     * @param currentState 当前追踪状态；null 表示控制器尚未建立。
     * @param currentRect 当前平滑框，用于判断条码种子是否与现框重合（重合则不重复打断）。
     */
    fun shouldApply(
        requested: TrackSeed,
        currentState: SubjectTrackState?,
        currentRect: NormRect? = null,
    ): Boolean {
        when (requested.source) {
            TrackSource.TAP -> return true
            TrackSource.GUIDE -> return currentState == null ||
                currentState == SubjectTrackState.SEARCHING ||
                currentState == SubjectTrackState.LOST

            TrackSource.MOTION -> {
                // 已有稳定主体时，运动轮廓不抢；SEARCHING/LOST 下可自动播种。
                if (currentState == SubjectTrackState.STABLE || currentState == SubjectTrackState.LOCKED) return false
                return true
            }

            TrackSource.BARCODE -> {
                // 条码是强证据：稳定且新种子与现框高度重合时无需重置；否则允许纠偏重锚。
                if (currentState == SubjectTrackState.STABLE && currentRect != null) {
                    return TrackGeometry.iou(requested.rect, currentRect) < BARCODE_REDUNDANT_IOU
                }
                return true
            }

            TrackSource.FLOW, TrackSource.REACQUIRE -> return true
        }
    }

    private const val BARCODE_REDUNDANT_IOU = 0.6f
}

/**
 * 待应用种子的连续启动失败预算（纯 JVM）。
 *
 * 同一个坏种子（低纹理/失焦导致检不到角点、种子矩形过小、坐标映射为空）在相机帧上最多重试
 * [maxAttempts] 次；耗尽后调用方必须丢弃该 pending 种子并补发缺失心跳/安排重捕。
 * 否则坏种子会永久占住 pending 位，短路引导重捕，且 tracker 无观测又无 missing 心跳，
 * 状态机与动态框会冻结在旧状态。每次安置新种子或启动成功后调用 [reset]。
 */
class SeedRetryBudget(private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS) {
    private var failures = 0

    /** 记录一次启动失败；返回 true 表示预算已耗尽，调用方应丢弃种子。 */
    fun onFailure(): Boolean {
        failures += 1
        return failures >= maxAttempts
    }

    /** 安置新种子或启动成功后清零失败计数。 */
    fun reset() {
        failures = 0
    }

    val attemptCount: Int get() = failures

    companion object {
        /** 与 Hub 的 120ms 重试节拍配合，默认约 480ms 内判死一个坏种子。 */
        const val DEFAULT_MAX_ATTEMPTS = 4
    }
}
