package com.meditag.app.camera.tracking

import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.meditag.app.camera.FullFrameLuma
import com.meditag.domain.capture.RoiGeometry
import com.meditag.domain.model.NormPoint
import com.meditag.domain.tracking.SeedRetryBudget
import com.meditag.domain.tracking.SubjectSeedPolicy
import com.meditag.domain.tracking.SubjectTrackState
import com.meditag.domain.tracking.TrackGeometry
import com.meditag.domain.tracking.TrackSeed
import com.meditag.presentation.tracking.SubjectTrackingController

/**
 * 主体追踪在 app 层的编排中枢（设计文档 §5.1）：
 * 相机帧 → 降采样灰度 → OpenCV 跟踪 → 坐标变换到视口 → 喂给 presentation 的 [controller]；
 * 同时负责帧节流、种子（引导/点按/条码/丢失重捕）编排与耗时统计。
 *
 * 线程模型：除 [offerBarcode] 仅写一个 volatile 引用外，所有方法都必须在相机分析单线程调用
 * （session 会把主线程的点按/激活切换 post 到 analysisExecutor），因此内部无需加锁。
 *
 * 坐标空间：OpenCV 与条码点都在「未旋转降采样 sensor 归一化」空间；
 * 引导框/点按与 Overlay 在 PreviewView 视口归一化空间，统一经 [RoiGeometry] 正反映射。
 */
class SubjectTrackerHub(
    private val controller: SubjectTrackingController,
) {
    private val tracker = OpenCvSubjectTracker()
    private var reuseLuma: ByteArray? = null

    private var active = false
    private var lastTickMs = 0L
    private var lastSeedAttemptMs = 0L
    private var lastGuideArmMs = 0L

    /** 已通过种子策略、等待在下一帧上启动 tracker 的种子（视口空间，fixedSensorRect 非空时为条码直给）。 */
    private var pendingSeed: PendingSeed? = null

    /** 同一个 pending 种子连续启动失败的预算，耗尽即丢弃，防止坏种子永久阻塞重捕。 */
    private val seedBudget = SeedRetryBudget()

    /** 静默条码引擎在主线程回调时投递的 sensor 归一化角点，下一帧消费。 */
    @Volatile
    private var pendingBarcodePoints: List<NormPoint>? = null

    // ---- 性能/健康统计（仅日志，不进 UiState）----
    private var windowStartMs = 0L
    private var windowFrames = 0
    private val costSamples = LongArray(STAT_WINDOW)
    private var costIndex = 0
    private var lostEvents = 0

    private class PendingSeed(val seed: TrackSeed, val fixedSensorRect: com.meditag.domain.tracking.NormRect?)

    /** 进入/退出 AI 采集；退出时释放原生 Mat 并清空高频状态，避免离开相机后继续跑 CV。 */
    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (value) {
            resetCycle(armGuide = true)
        } else {
            resetCycle(armGuide = false)
            tracker.reset()
        }
    }

    /** 老人点按预览（视口归一化坐标）；TAP 种子恒被采纳，立即安排重播种。 */
    fun onViewportTap(vx: Float, vy: Float) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        val requested = SubjectSeedPolicy.tapSeed(vx, vy, now)
        val accepted = controller.evaluateSeed(requested) ?: return
        armSeed(PendingSeed(accepted, fixedSensorRect = null))
    }

    /** 静默条码引擎读到码：投递 sensor 归一化角点，在下一个分析帧统一做坐标换算与策略判定。 */
    fun offerBarcode(points: List<NormPoint>) {
        if (active && points.size >= 3) pendingBarcodePoints = points
    }

    /**
     * 每个相机分析帧调用（内部按 [TRACK_INTERVAL_MS] 节流）。
     *
     * @param viewportAspect PreviewView 可见区域宽/高，由会话的布局监听维护。
     */
    fun onAnalysisFrame(proxy: ImageProxy, now: Long, viewportAspect: Float) {
        if (!active) return

        // 条码种子优先于节流：码是强证据，但实际启动仍合并到下面的 tick，延迟 ≤ 一个间隔。
        pendingBarcodePoints?.let { points ->
            pendingBarcodePoints = null
            applyBarcodeSeed(points, proxy, viewportAspect, now)
        }

        if (now - lastTickMs < TRACK_INTERVAL_MS) return
        lastTickMs = now

        val frame = FullFrameLuma.read(proxy, reuseLuma) ?: return
        reuseLuma = frame.luma
        val rotation = proxy.imageInfo.rotationDegrees
        val displayAspect = RoiGeometry.displayWidth(rotation, frame.width, frame.height).toFloat() /
            RoiGeometry.displayHeight(rotation, frame.width, frame.height).toFloat()

        // 有待应用种子时先尝试启动 tracker（失败如无特征点，则按节流重试；成功则同帧继续跟踪）。
        val pending = pendingSeed
        if (pending != null) {
            if (now - lastSeedAttemptMs >= SEED_RETRY_INTERVAL_MS) {
                lastSeedAttemptMs = now
                val sensorRect = pending.fixedSensorRect
                    ?: viewportRectToSensor(pending.seed.rect, rotation, displayAspect, viewportAspect)
                val started = sensorRect != null &&
                    tracker.start(frame.luma, frame.width, frame.height, sensorRect)
                if (started) {
                    pendingSeed = null
                    seedBudget.reset()
                } else if (seedBudget.onFailure()) {
                    // 连续失败耗尽预算：丢弃坏种子，避免它永久占住 pending 位短路引导重捕。
                    // tracker 若仍持有旧轨迹（原子重播种失败保留），下方继续跟踪旧主体；否则走 missing 心跳。
                    pendingSeed = null
                    seedBudget.reset()
                }
            }
            // 无任何可用轨迹时必须补发 missing 心跳：否则 LOCKED/STABLE 的 500ms 丢失超时永远不推进，
            // 状态胶囊与动态框会冻结；SEARCHING 下 onMissing 为安全 no-op。
            if (!tracker.isSeeded) {
                controller.onMissing(now)
                maybeRearmGuide(now)
                return
            }
        }

        if (!tracker.isSeeded) {
            controller.onMissing(now)
            maybeRearmGuide(now)
            return
        }

        val startNanos = System.nanoTime()
        val result = tracker.track(frame.luma, frame.width, frame.height)
        val costMs = (System.nanoTime() - startNanos) / 1_000_000L
        recordCost(costMs, now)

        if (result == null) {
            controller.onMissing(now)
            if (controller.current?.state == SubjectTrackState.LOST) lostEvents++
            maybeRearmGuide(now)
            return
        }

        val viewportCorners = result.corners.map { c ->
            RoiGeometry.sensorNormalizedToViewport(
                c.x, c.y, rotation, displayAspect, viewportAspect,
            )
        }
        controller.onObservation(
            rawCorners = viewportCorners,
            confidence = result.confidence,
            inlierRatio = result.inlierRatio,
            atMs = now,
        )
    }

    /** 条码角点（sensor 空间）→ 外扩种子 → 转视口做策略判定 → 记录 sensor 直给矩形供启动。 */
    private fun applyBarcodeSeed(
        points: List<NormPoint>,
        proxy: ImageProxy,
        viewportAspect: Float,
        now: Long,
    ) {
        val sensorSeed = SubjectSeedPolicy.barcodeSeed(points, now) ?: return
        val rotation = proxy.imageInfo.rotationDegrees
        val sensorW = proxy.width
        val sensorH = proxy.height
        val displayAspect = RoiGeometry.displayWidth(rotation, sensorW, sensorH).toFloat() /
            RoiGeometry.displayHeight(rotation, sensorW, sensorH).toFloat()
        val viewportRect = sensorRectToViewport(sensorSeed.rect, rotation, displayAspect, viewportAspect)
            ?: return
        val viewportSeed = TrackSeed(viewportRect, sensorSeed.source, now)
        val accepted = controller.evaluateSeed(viewportSeed) ?: return
        armSeed(PendingSeed(accepted, fixedSensorRect = sensorSeed.rect))
    }

    /** LOST/SEARCHING 且没有待处理种子时，按节流用静态引导框自动重捕（不抢 LOCKED/STABLE）。 */
    private fun maybeRearmGuide(now: Long) {
        if (pendingSeed != null) return
        if (now - lastGuideArmMs < GUIDE_REARM_INTERVAL_MS) return
        val guide = SubjectSeedPolicy.guideSeed(now)
        val accepted = controller.evaluateSeed(guide) ?: return
        armSeed(PendingSeed(accepted, fixedSensorRect = null))
        lastGuideArmMs = now
    }

    /** 安置新的待应用种子并重置失败预算（点按/条码/引导/周期启动的唯一入口）。 */
    private fun armSeed(pending: PendingSeed) {
        pendingSeed = pending
        seedBudget.reset()
    }

    private fun resetCycle(armGuide: Boolean) {
        tracker.reset()
        reuseLuma = null
        pendingBarcodePoints = null
        pendingSeed = null
        seedBudget.reset()
        lastTickMs = 0L
        lastSeedAttemptMs = 0L
        lastGuideArmMs = 0L
        controller.reset()
        windowStartMs = SystemClock.elapsedRealtime()
        windowFrames = 0
        costIndex = 0
        lostEvents = 0
        if (armGuide) {
            // 直接放一个引导种子（视口空间）；首帧到达且几何就绪后启动。
            val now = SystemClock.elapsedRealtime()
            armSeed(PendingSeed(SubjectSeedPolicy.guideSeed(now), fixedSensorRect = null))
            lastGuideArmMs = now
        }
    }

    private fun viewportRectToSensor(
        rect: com.meditag.domain.tracking.NormRect,
        rotation: Int,
        displayAspect: Float,
        viewportAspect: Float,
    ): com.meditag.domain.tracking.NormRect? =
        TrackGeometry.boundingRect(
            TrackGeometry.corners(rect).map { p ->
                RoiGeometry.viewportNormalizedToSensor(p.x, p.y, rotation, displayAspect, viewportAspect)
            },
        )

    private fun sensorRectToViewport(
        rect: com.meditag.domain.tracking.NormRect,
        rotation: Int,
        displayAspect: Float,
        viewportAspect: Float,
    ): com.meditag.domain.tracking.NormRect? =
        TrackGeometry.boundingRect(
            TrackGeometry.corners(rect).map { p ->
                RoiGeometry.sensorNormalizedToViewport(p.x, p.y, rotation, displayAspect, viewportAspect)
            },
        )

    private fun recordCost(costMs: Long, now: Long) {
        costSamples[costIndex] = costMs
        costIndex = (costIndex + 1) % STAT_WINDOW
        windowFrames++
        if (now - windowStartMs >= STAT_WINDOW_MS) {
            val sorted = costSamples.copyOfRange(0, minOf(windowFrames, STAT_WINDOW)).sorted()
            if (sorted.isNotEmpty()) {
                val p50 = sorted[sorted.size / 2]
                val p95 = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
                val fps = windowFrames * 1000.0 / (now - windowStartMs).coerceAtLeast(1)
                Log.i(
                    TAG,
                    "track window frames=$windowFrames fps=${"%.1f".format(fps)} " +
                        "costP50=${p50}ms costP95=${p95}ms lostEvents=$lostEvents",
                )
            }
            windowStartMs = now
            windowFrames = 0
            costIndex = 0
        }
    }

    private companion object {
        const val TAG = "SubjectTrackerHub"
        const val TRACK_INTERVAL_MS = 50L // 最多约 20 次/秒，兼顾流畅与发热
        const val SEED_RETRY_INTERVAL_MS = 120L
        const val GUIDE_REARM_INTERVAL_MS = 600L
        const val STAT_WINDOW_MS = 5000L
        const val STAT_WINDOW = 128
    }
}
