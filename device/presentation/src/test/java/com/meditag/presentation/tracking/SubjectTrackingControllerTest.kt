package com.meditag.presentation.tracking

import com.meditag.domain.model.NormPoint
import com.meditag.domain.tracking.SubjectSeedPolicy
import com.meditag.domain.tracking.SubjectTrackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SubjectTrackingControllerTest {

    private fun quad(shift: Float = 0f): List<NormPoint> = listOf(
        NormPoint(0.10f + shift, 0.20f + shift),
        NormPoint(0.80f + shift, 0.20f + shift),
        NormPoint(0.80f + shift, 0.70f + shift),
        NormPoint(0.10f + shift, 0.70f + shift),
    )

    @Test
    fun `initial state is searching with no subject`() {
        val controller = SubjectTrackingController()

        assertEquals(SubjectTrackState.SEARCHING, controller.phase.value)
        assertNull(controller.subject.value)
        assertNull(controller.current)
    }

    @Test
    fun `first high confidence observation locks and publishes four corners`() {
        val controller = SubjectTrackingController()

        controller.onObservation(quad(), confidence = 0.9f, inlierRatio = 0.9f, atMs = 1_000L)

        assertEquals(SubjectTrackState.LOCKED, controller.phase.value)
        val subject = controller.subject.value
        assertNotNull(subject)
        assertEquals(SubjectTrackState.LOCKED, subject!!.state)
        assertEquals(4, subject.corners.size)
        // 首帧 EMA 直接吸附原始角点。
        assertEquals(0.10f, subject.corners[0].x, 1e-6f)
        assertEquals(0.20f, subject.corners[0].y, 1e-6f)
    }

    @Test
    fun `continuous good observations become stable after hold duration`() {
        val controller = SubjectTrackingController()

        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 0L)
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 100L)
        assertEquals(SubjectTrackState.LOCKED, controller.phase.value)

        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 400L)
        assertEquals(SubjectTrackState.STABLE, controller.phase.value)
        assertEquals(SubjectTrackState.STABLE, controller.subject.value!!.state)
    }

    @Test
    fun `missing frames keep state inside timeout then go lost and retain last box`() {
        val controller = SubjectTrackingController()
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 0L)
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 400L)
        assertEquals(SubjectTrackState.STABLE, controller.phase.value)

        // 距上次高质量观测 100ms，仍在 500ms 超时窗内：保持 STABLE。
        controller.onMissing(atMs = 500L)
        assertEquals(SubjectTrackState.STABLE, controller.phase.value)
        assertEquals(SubjectTrackState.STABLE, controller.subject.value!!.state)

        // 超过 500ms：转 LOST，但保留最后一帧矩形供灰虚线绘制。
        controller.onMissing(atMs = 1_000L)
        assertEquals(SubjectTrackState.LOST, controller.phase.value)
        val lost = controller.subject.value
        assertNotNull(lost)
        assertEquals(SubjectTrackState.LOST, lost!!.state)
        assertEquals(4, lost.corners.size)
    }

    @Test
    fun `missing before ever locking stays searching without subject`() {
        val controller = SubjectTrackingController()

        controller.onMissing(atMs = 100L)
        controller.onMissing(atMs = 2_000L)

        assertEquals(SubjectTrackState.SEARCHING, controller.phase.value)
        assertNull(controller.subject.value)
    }

    @Test
    fun `observations with wrong corner count are ignored`() {
        val controller = SubjectTrackingController()

        controller.onObservation(
            listOf(NormPoint(0f, 0f), NormPoint(1f, 0f), NormPoint(1f, 1f)),
            confidence = 0.99f,
            inlierRatio = 1f,
            atMs = 0L,
        )

        assertNull(controller.subject.value)
        assertEquals(SubjectTrackState.SEARCHING, controller.phase.value)
    }

    @Test
    fun `corner smoothing interpolates between consecutive observations`() {
        val controller = SubjectTrackingController()

        controller.onObservation(quad(shift = 0f), 0.9f, 0.9f, atMs = 0L)
        controller.onObservation(quad(shift = 0.4f), 0.9f, 0.9f, atMs = 50L)

        // alpha=0.55：首帧吸附 0.10，二帧 0.10 + 0.55 * (0.50 - 0.10) = 0.32
        assertEquals(0.32f, controller.subject.value!!.corners[0].x, 1e-6f)
    }

    @Test
    fun `guide seed is accepted while searching or lost but rejected while locked`() {
        val controller = SubjectTrackingController()

        val guide = SubjectSeedPolicy.guideSeed(nowMs = 0L)
        assertNotNull(controller.evaluateSeed(guide))

        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 10L)
        assertEquals(SubjectTrackState.LOCKED, controller.phase.value)
        assertNull(controller.evaluateSeed(SubjectSeedPolicy.guideSeed(nowMs = 20L)))

        controller.onMissing(atMs = 2_000L)
        assertEquals(SubjectTrackState.LOST, controller.phase.value)
        assertNotNull(controller.evaluateSeed(SubjectSeedPolicy.guideSeed(nowMs = 2_100L)))
    }

    @Test
    fun `tap seed always accepted even when stable and resets smoother`() {
        val controller = SubjectTrackingController()
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 0L)
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 400L)
        assertEquals(SubjectTrackState.STABLE, controller.phase.value)

        val tap = SubjectSeedPolicy.tapSeed(0.5f, 0.5f, nowMs = 500L)
        val accepted = controller.evaluateSeed(tap)
        assertNotNull(accepted)
        assertEquals(tap.rect, accepted!!.rect)

        // 重置后下一帧观测直接吸附，不与旧框做 EMA。
        controller.onObservation(quad(shift = 0.3f), 0.9f, 0.9f, atMs = 520L)
        assertEquals(0.40f, controller.subject.value!!.corners[0].x, 1e-6f)
    }

    @Test
    fun `reset clears subject and phase back to searching`() {
        val controller = SubjectTrackingController()
        controller.onObservation(quad(), 0.9f, 0.9f, atMs = 0L)
        assertEquals(SubjectTrackState.LOCKED, controller.phase.value)

        controller.reset()

        assertEquals(SubjectTrackState.SEARCHING, controller.phase.value)
        assertNull(controller.subject.value)
    }
}

class SubjectPillPlacerTest {

    // 真机横屏采集容器约 2505x1030px（density 3），顶部 HUD 保留 80dp=240px。
    @Test
    fun `high guide box flips pill inside so it clears the top HUD reserved zone`() {
        val placement = SubjectPillPlacer.plan(
            centerXN = 0.5f,
            topN = 0.25f,
            pillWidthPx = 200,
            pillHeightPx = 102,
            containerWidthPx = 2505,
            containerHeightPx = 1030,
            topReservedPx = 240f,
            edgeGapPx = 24f,
            sideMarginPx = 36f,
        )

        // 复现真机遮挡：外侧 y≈131 < 保留线 240，必须翻转进框内。
        assertEquals(true, placement.placedInside)
        assertEquals(1152, placement.xPx)
        assert(placement.yPx >= 240) { "pill top ${placement.yPx} must stay below HUD reserved line" }
        assert(placement.yPx + 102 <= 1030)
    }

    @Test
    fun `lower box keeps pill outside above the top edge`() {
        val placement = SubjectPillPlacer.plan(
            centerXN = 0.5f,
            topN = 0.5f,
            pillWidthPx = 200,
            pillHeightPx = 102,
            containerWidthPx = 1000,
            containerHeightPx = 1000,
            topReservedPx = 100f,
            edgeGapPx = 24f,
            sideMarginPx = 20f,
        )

        assertEquals(false, placement.placedInside)
        // boxTop=500；500-102-24=374
        assertEquals(374, placement.yPx)
        assertEquals(400, placement.xPx)
    }

    @Test
    fun `horizontal position clamps inside side margins near edges`() {
        val right = SubjectPillPlacer.plan(
            centerXN = 0.99f,
            topN = 0.5f,
            pillWidthPx = 400,
            pillHeightPx = 80,
            containerWidthPx = 1000,
            containerHeightPx = 1000,
            topReservedPx = 100f,
            edgeGapPx = 20f,
            sideMarginPx = 20f,
        )
        assertEquals(580, right.xPx) // 1000 - 400 - 20

        val left = SubjectPillPlacer.plan(
            centerXN = 0.01f,
            topN = 0.5f,
            pillWidthPx = 400,
            pillHeightPx = 80,
            containerWidthPx = 1000,
            containerHeightPx = 1000,
            topReservedPx = 100f,
            edgeGapPx = 20f,
            sideMarginPx = 20f,
        )
        assertEquals(20, left.xPx)
    }

    @Test
    fun `oversized pill is vertically clamped to container without breaking`() {
        val placement = SubjectPillPlacer.plan(
            centerXN = 0.5f,
            topN = 0.9f,
            pillWidthPx = 300,
            pillHeightPx = 820,
            containerWidthPx = 1000,
            containerHeightPx = 1000,
            topReservedPx = 100f,
            edgeGapPx = 20f,
            sideMarginPx = 20f,
        )

        // boxTop=900，外侧 y=900-820-20=60 < 保留线 100 → 翻转进框；
        // 框内期望 y=920，但底部上限 maxY=1000-820-20=160，故夹到 160 且不溢出容器。
        assertEquals(true, placement.placedInside)
        assertEquals(160, placement.yPx)
        assert(placement.yPx >= 100)
        assert(placement.yPx + 820 <= 1000)
    }
}
