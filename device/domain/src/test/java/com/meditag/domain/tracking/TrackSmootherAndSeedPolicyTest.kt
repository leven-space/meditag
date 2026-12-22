package com.meditag.domain.tracking

import com.meditag.domain.model.NormPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSmootherTest {

    private val corners = listOf(
        NormPoint(0f, 0f),
        NormPoint(1f, 0f),
        NormPoint(1f, 1f),
        NormPoint(0f, 1f),
    )

    @Test
    fun firstObservationSnapsThenEma() {
        val smoother = CornerEmaSmoother(alpha = 0.5f)
        val first = smoother.smooth(corners)
        assertEquals(corners, first)

        val moved = corners.map { NormPoint(it.x + 0.2f, it.y) }
        val second = smoother.smooth(moved)
        // 0.5 EMA：x = 0 + 0.5*(0.2) = 0.1（原 x=0 的两个点）。
        assertEquals(0.1f, second[0].x, 1e-6f)
        assertEquals(0.1f, second[3].x, 1e-6f)
        // 原来 x=1 的点：1 + 0.5*0.2 = 1.1。
        assertEquals(1.1f, second[1].x, 1e-6f)
    }

    @Test
    fun resetSnapsAgain() {
        val smoother = CornerEmaSmoother(0.5f)
        smoother.smooth(corners)
        smoother.reset()
        assertFalse(smoother.hasState)
        val moved = corners.map { NormPoint(it.x + 0.3f, it.y) }
        assertEquals(moved, smoother.smooth(moved))
    }

    @Test
    fun mismatchedSizeResetsInsteadOfInterpolating() {
        val smoother = CornerEmaSmoother(0.5f)
        smoother.smooth(corners)
        val three = corners.take(3)
        val out = smoother.smooth(three)
        assertEquals(3, out.size)
        assertEquals(three, out)
    }
}

class SubjectStatePolicyTest {

    @Test
    fun locksThenStableThenLostWithHysteresis() {
        val policy = SubjectStatePolicy(stableHoldMs = 350, lostTimeoutMs = 500)
        assertEquals(SubjectTrackState.SEARCHING, policy.state)

        assertEquals(SubjectTrackState.LOCKED, policy.onGoodObservation(0.9f, 0L))
        // 持续高质量超过驻留时间 → STABLE。
        assertEquals(SubjectTrackState.STABLE, policy.onGoodObservation(0.9f, 400L))

        // 短暂弱观测/缺帧在超时窗内保持 STABLE，避免闪烁。
        assertEquals(SubjectTrackState.STABLE, policy.onWeakObservation(420L))
        assertEquals(SubjectTrackState.STABLE, policy.onMissing(800L)) // 距 lastGood=400 为 400ms

        // 超过丢失超时 → LOST。
        assertEquals(SubjectTrackState.LOST, policy.onMissing(950L))

        // 重新拿到高质量观测 → 先 LOCKED，驻留后 STABLE。
        assertEquals(SubjectTrackState.LOCKED, policy.onGoodObservation(0.9f, 1000L))
        assertEquals(SubjectTrackState.STABLE, policy.onGoodObservation(0.9f, 1400L))
    }

    @Test
    fun lowConfidenceCountsAsWeak() {
        val policy = SubjectStatePolicy(goodConfidenceThreshold = 0.45f)
        policy.onGoodObservation(0.9f, 0L)
        // 低置信度走 weak 分支：驻留计时清空，且不刷新 lastGood。
        assertEquals(SubjectTrackState.LOCKED, policy.onGoodObservation(0.2f, 100L))
        assertEquals(SubjectTrackState.LOST, policy.onMissing(700L))
    }

    @Test
    fun neverLockedStaysSearchingOnMissing() {
        val policy = SubjectStatePolicy()
        policy.onMissing(100L)
        policy.onMissing(900L)
        assertEquals(SubjectTrackState.SEARCHING, policy.state)
    }

    @Test
    fun resetReturnsToSearching() {
        val policy = SubjectStatePolicy()
        policy.onGoodObservation(0.9f, 0L)
        policy.onGoodObservation(0.9f, 1000L)
        assertEquals(SubjectTrackState.STABLE, policy.state)
        policy.reset()
        assertEquals(SubjectTrackState.SEARCHING, policy.state)
    }
}

class SubjectSeedPolicyTest {

    @Test
    fun guideOnlyAppliesWhenNoActiveTrack() {
        val seed = SubjectSeedPolicy.guideSeed(0L)
        assertTrue(SubjectSeedPolicy.shouldApply(seed, null))
        assertTrue(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.SEARCHING))
        assertTrue(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.LOST))
        assertFalse(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.LOCKED))
        assertFalse(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.STABLE))
    }

    @Test
    fun tapAlwaysAppliesAndClamps() {
        val edge = SubjectSeedPolicy.tapSeed(1.2f, -0.5f, 0L)
        assertTrue(SubjectSeedPolicy.shouldApply(edge, SubjectTrackState.STABLE))
        assertTrue(edge.rect.left >= 0f && edge.rect.right <= 1f)
        assertTrue(edge.rect.top >= 0f && edge.rect.bottom <= 1f)
        assertEquals(1f, edge.rect.right, 1e-6f)
        assertEquals(0f, edge.rect.top, 1e-6f)
        assertEquals(TrackSource.TAP, edge.source)
    }

    @Test
    fun barcodeSeedExpandsThinCodeBox() {
        // 一条水平细条码居中。
        val points = listOf(
            NormPoint(0.35f, 0.48f),
            NormPoint(0.65f, 0.48f),
            NormPoint(0.65f, 0.52f),
            NormPoint(0.35f, 0.52f),
        )
        val seed = SubjectSeedPolicy.barcodeSeed(points, 0L)
        requireNotNull(seed)
        assertEquals(TrackSource.BARCODE, seed.source)
        // 纵向外扩应明显大于原条码高度。
        assertTrue(seed.rect.height > 0.04f * 3f)
        assertTrue(seed.rect.width > 0.30f)
        assertTrue(seed.rect.left >= 0f && seed.rect.right <= 1f)
    }

    @Test
    fun barcodeSeedRejectsEmpty() {
        assertNull(SubjectSeedPolicy.barcodeSeed(emptyList(), 0L))
    }

    @Test
    fun redundantBarcodeDoesNotInterruptStableTrack() {
        val current = SubjectSeedPolicy.guideSeed(0L).rect
        // 用与当前框几乎一致的条码种子（构造包围盒≈guide 框）。
        val sameArea = SubjectSeedPolicy.barcodeSeed(
            listOf(
                NormPoint(current.left + 0.01f, current.top + 0.2f),
                NormPoint(current.right - 0.01f, current.top + 0.2f),
                NormPoint(current.right - 0.01f, current.top + 0.22f),
                NormPoint(current.left + 0.01f, current.top + 0.22f),
            ),
            0L,
        )
        requireNotNull(sameArea)
        // 外扩后的种子可能比 guide 大；直接构造一个与 current 等高重合的 BARCODE 种子验证 IoU 闸门。
        val overlapping = TrackSeed(current, TrackSource.BARCODE, 0L)
        assertFalse(SubjectSeedPolicy.shouldApply(overlapping, SubjectTrackState.STABLE, current))
        // 但非 STABLE 状态允许纠偏。
        assertTrue(SubjectSeedPolicy.shouldApply(overlapping, SubjectTrackState.LOCKED, current))
    }

    @Test
    fun motionDoesNotStealStableTrack() {
        val seed = SubjectSeedPolicy.motionSeed(NormRect(0.2f, 0.2f, 0.8f, 0.8f), 0L)
        requireNotNull(seed)
        assertFalse(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.STABLE))
        assertTrue(SubjectSeedPolicy.shouldApply(seed, SubjectTrackState.SEARCHING))
    }
}

class SeedRetryBudgetTest {

    @Test
    fun signalsExhaustedOnlyAfterMaxFailures() {
        val budget = SeedRetryBudget(maxAttempts = 3)
        assertFalse(budget.onFailure()) // 第 1 次失败：仍可重试
        assertEquals(1, budget.attemptCount)
        assertFalse(budget.onFailure()) // 第 2 次
        assertTrue(budget.onFailure()) // 第 3 次：预算耗尽，调用方应丢弃种子
        assertEquals(3, budget.attemptCount)
    }

    @Test
    fun resetClearsFailureCount() {
        val budget = SeedRetryBudget(maxAttempts = 2)
        assertFalse(budget.onFailure())
        assertTrue(budget.onFailure()) // 第 2 次失败耗尽
        budget.reset()
        assertEquals(0, budget.attemptCount)
        assertFalse(budget.onFailure())
    }

    @Test
    fun defaultBudgetGivesSeveralQuickRetries() {
        val budget = SeedRetryBudget()
        repeat(SeedRetryBudget.DEFAULT_MAX_ATTEMPTS - 1) {
            assertFalse(budget.onFailure())
        }
        assertTrue(budget.onFailure())
    }
}
