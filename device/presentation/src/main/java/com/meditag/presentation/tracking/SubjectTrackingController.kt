package com.meditag.presentation.tracking

import com.meditag.domain.model.NormPoint
import com.meditag.domain.tracking.CornerEmaSmoother
import com.meditag.domain.tracking.SubjectSeedPolicy
import com.meditag.domain.tracking.SubjectStatePolicy
import com.meditag.domain.tracking.SubjectTrackState
import com.meditag.domain.tracking.TrackSource
import com.meditag.domain.tracking.TrackedSubject
import com.meditag.domain.tracking.TrackGeometry
import com.meditag.domain.tracking.TrackSeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 主体追踪的 presentation 侧控制器（由 [com.meditag.presentation.EntryViewModel] 直接 new，
 * 与 CaptureController 同模式，不进 Hilt 图）。
 *
 * 职责（设计文档 §5.1）：持有**独立高频状态** [subject]（仅 SubjectTrackingOverlay 局部订阅），
 * 以及**低频相位** [phase]（供静态引导框做交接淡出，避免高频坐标触发整个采集 Overlay 重组）；
 * 内部用 domain 的 [CornerEmaSmoother] / [SubjectStatePolicy] / [SubjectSeedPolicy] 做平滑、
 * 相位迟滞与种子采纳判定。
 *
 * 线程约束：所有 onXxx / [evaluateSeed] / [reset] 都在相机分析单线程上由 app 层 Hub 串行调用；
 * StateFlow 自身跨线程可读，Compose 在主线程 collect。
 */
class SubjectTrackingController {

    private val smoother = CornerEmaSmoother(CORNER_ALPHA)
    private val statePolicy = SubjectStatePolicy()

    private val _subject = MutableStateFlow<TrackedSubject?>(null)
    val subject: StateFlow<TrackedSubject?> = _subject.asStateFlow()

    /** 低频相位：仅在状态真正变化时发射（StateFlow 自动去重），静态框据此淡出/接管。 */
    private val _phase = MutableStateFlow(SubjectTrackState.SEARCHING)
    val phase: StateFlow<SubjectTrackState> = _phase.asStateFlow()

    /** 当前平滑主体快照（种子策略判定需要当前矩形）；从未锁定时为 null。 */
    val current: TrackedSubject? get() = _subject.value

    /**
     * 采纳一帧来自 OpenCV 的原始观测（四角已是视口归一化坐标）：
     * EMA 平滑 → 包围盒 → 相位状态机 → 发射高频状态。
     */
    fun onObservation(
        rawCorners: List<NormPoint>,
        confidence: Float,
        inlierRatio: Float,
        atMs: Long,
        source: TrackSource = TrackSource.FLOW,
    ) {
        if (rawCorners.size != CornerEmaSmoother.CORNER_COUNT) return
        val corners = smoother.smooth(rawCorners)
        val rect = TrackGeometry.boundingRect(corners) ?: return
        val newState = statePolicy.onGoodObservation(confidence, atMs)
        publishPhase(newState)
        _subject.value = TrackedSubject(
            state = newState,
            rect = rect,
            corners = corners,
            confidence = confidence,
            source = source,
            updatedAtMs = atMs,
        )
    }

    /** 追踪器本帧无可靠结果；在迟滞超时窗内保持原相位，超时转 LOST 并保留最后一帧框（灰虚线）。 */
    fun onMissing(atMs: Long) {
        val newState = statePolicy.onMissing(atMs)
        publishPhase(newState)
        val prev = _subject.value ?: return
        if (prev.state != newState) {
            _subject.value = prev.copy(state = newState, updatedAtMs = atMs)
        }
    }

    /**
     * 种子请求（点按 / 条码 / 引导框 / 重捕）。通过 [SubjectSeedPolicy] 判定是否可打断当前追踪；
     * 采纳时重置角点 EMA，使下一帧观测直接吸附到新主体，避免从旧框插值出怪框。
     *
     * 注意：SEARCHING 阶段不立即发射动态框（设计 §2.2：SEARCHING 由静态引导框表达），
     * 动态框直到第一帧可靠观测（LOCKED）才出现。
     */
    fun evaluateSeed(seed: TrackSeed): TrackSeed? {
        val accepted = SubjectSeedPolicy.shouldApply(seed, statePolicy.state, _subject.value?.rect)
        if (!accepted) return null
        smoother.reset()
        return seed
    }

    /** 进入/退出 AI 采集会话时复位：清空轨迹、相位回到 SEARCHING、动态框消失。 */
    fun reset() {
        smoother.reset()
        statePolicy.reset()
        publishPhase(SubjectTrackState.SEARCHING)
        _subject.value = null
    }

    private fun publishPhase(newState: SubjectTrackState) {
        if (_phase.value != newState) _phase.value = newState
    }

    private companion object {
        const val CORNER_ALPHA = 0.55f
    }
}

/**
 * 追踪状态胶囊在 Overlay 容器内的像素定位结果。
 * @param placedInside 空间不足、胶囊被翻转到主体框内上沿时为 true（供测试与潜在样式区分）。
 */
data class SubjectPillPlacement(
    val xPx: Int,
    val yPx: Int,
    val placedInside: Boolean,
)

/**
 * 状态胶囊定位纯逻辑（从 Composable 抽出以便单测）：
 * 水平始终以主体中心居中并夹在容器边距内；垂直优先贴在主体上边框外侧，
 * 但若外侧顶部会侵入顶部 HUD 保留区（返回/标题/阶段胶囊那一行），则翻转到框内上沿，
 * 从根上避免真机出现「已锁定」压住「转一圈 · 剩 N 秒」的遮挡。
 */
object SubjectPillPlacer {

    fun plan(
        centerXN: Float,
        topN: Float,
        pillWidthPx: Int,
        pillHeightPx: Int,
        containerWidthPx: Int,
        containerHeightPx: Int,
        topReservedPx: Float,
        edgeGapPx: Float,
        sideMarginPx: Float,
    ): SubjectPillPlacement {
        val cw = containerWidthPx.coerceAtLeast(1)
        val ch = containerHeightPx.coerceAtLeast(1)
        val pw = pillWidthPx.coerceAtLeast(0).toFloat()
        val ph = pillHeightPx.coerceAtLeast(0).toFloat()
        val margin = sideMarginPx.coerceAtLeast(0f)

        val rawX = centerXN.coerceIn(0f, 1f) * cw - pw / 2f
        val maxX = (cw - pw - margin).coerceAtLeast(margin)
        val x = rawX.coerceIn(margin, maxX)

        val boxTopPx = topN.coerceIn(0f, 1f) * ch
        val outsideY = boxTopPx - ph - edgeGapPx
        val placedInside = outsideY < topReservedPx
        val preferredY = if (placedInside) boxTopPx + edgeGapPx else outsideY
        val maxY = (ch - ph - margin).coerceAtLeast(topReservedPx)
        val y = preferredY.coerceIn(topReservedPx, maxY)

        return SubjectPillPlacement(x.toInt(), y.toInt(), placedInside)
    }
}
