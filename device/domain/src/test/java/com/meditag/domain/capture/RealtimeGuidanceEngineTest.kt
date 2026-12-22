package com.meditag.domain.capture

import com.meditag.domain.model.MedicineCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeGuidanceEngineTest {

    private val goodSample = FrameSample(
        brightness = 0.5f,
        sharpness = 0.2f,
        detail = 0.2f,
        stability = 0.95f,
        textCoverage = 0.1f,
    )

    private val darkSample = goodSample.copy(brightness = 0.05f)

    @Test
    fun start_resetsToActiveLookingForName() {
        val engine = RealtimeGuidanceEngine()
        val state = engine.start()
        assertTrue(state.active)
        assertEquals(RealtimeTarget.LOOK_NAME, state.target)
        assertEquals(0, state.attempts)
        assertFalse(state.inflight)
    }

    @Test
    fun grabBlockedDuringWarmup() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = 500L))
        assertEquals(0, engine.state.attempts)
    }

    @Test
    fun grabBlockedByPoorQualityAndRecordsIssue() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertFalse(engine.shouldGrabAndReserve(darkSample, nowMs = 2_000L))
        assertEquals(FrameIssue.TOO_DARK, engine.state.issue)
        assertEquals(0, engine.state.attempts)
    }

    @Test
    fun firstEligibleFrameReservesInflightAndCountsAttempt() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 1_300L))
        assertTrue(engine.state.inflight)
        assertEquals(1, engine.state.attempts)
        // 在途时不能再占一个名额
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = 1_400L))
    }

    @Test
    fun throttleEnforcedBetweenRequests() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 1_300L))
        engine.onCandidate(MedicineCandidate(name = "阿托伐他汀", nameConfidence = 0.9f), nowMs = 2_000L)
        assertFalse(engine.state.inflight)
        // 距上次请求不足 3 秒
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = 3_500L))
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 4_400L))
        assertEquals(2, engine.state.attempts)
    }

    @Test
    fun candidateMovesTargetFromNameToExpiryToReady() {
        val engine = RealtimeGuidanceEngine().also { it.start() }

        engine.onCandidate(MedicineCandidate(name = "阿托伐他汀", nameConfidence = 0.9f), nowMs = 2_000L)
        assertEquals(RealtimeTarget.LOOK_EXPIRY, engine.state.target)
        assertTrue(engine.state.nameFound)
        assertFalse(engine.state.expiryFound)

        engine.onCandidate(
            MedicineCandidate(expiryDate = "2027-03", expiryDateConfidence = 0.9f),
            nowMs = 5_000L,
        )
        assertEquals(RealtimeTarget.READY, engine.state.target)
        assertTrue(engine.state.nameFound)
        assertTrue(engine.state.expiryFound)
    }

    @Test
    fun emptyCandidateKeepsPreviousFindings() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        engine.onCandidate(MedicineCandidate(name = "阿托伐他汀", nameConfidence = 0.9f), nowMs = 2_000L)
        engine.onCandidate(MedicineCandidate(), nowMs = 5_000L)
        assertTrue(engine.state.nameFound)
        assertEquals(RealtimeTarget.LOOK_EXPIRY, engine.state.target)
    }

    @Test
    fun readyRequestsAutoFinishOnlyAfterStableWindowAndOnce() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        engine.onCandidate(
            MedicineCandidate(
                name = "阿托伐他汀",
                nameConfidence = 0.9f,
                expiryDate = "2027-03",
                expiryDateConfidence = 0.9f,
            ),
            nowMs = 5_000L,
        )
        assertEquals(RealtimeTarget.READY, engine.state.target)

        engine.onTick(5_700L)
        assertFalse(engine.state.autoFinishRequested)

        engine.onTick(5_800L)
        assertTrue(engine.state.autoFinishRequested)

        // 已请求后不再重复置位/抖动
        engine.onTick(9_000L)
        assertTrue(engine.state.autoFinishRequested)
    }

    @Test
    fun failureReleasesInflightAndAllowsRetryAfterInterval() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 1_300L))
        engine.onRequestFailed()
        assertFalse(engine.state.inflight)
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = 2_000L))
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 4_400L))
        assertEquals(2, engine.state.attempts)
    }

    @Test
    fun maxAttemptsCapsRequests() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        var now = 1_300L
        repeat(RealtimeGuidanceEngine.MAX_ATTEMPTS) {
            assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = now))
            engine.onCandidate(MedicineCandidate(), nowMs = now + 500L)
            now += RealtimeGuidanceEngine.MIN_INTERVAL_MS + 100L
        }
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = now + 10_000L))
        assertEquals(RealtimeGuidanceEngine.MAX_ATTEMPTS, engine.state.attempts)
    }

    @Test
    fun stopDeactivatesAndClearsInflight() {
        val engine = RealtimeGuidanceEngine().also { it.start() }
        assertTrue(engine.shouldGrabAndReserve(goodSample, nowMs = 1_300L))
        val stopped = engine.stop()
        assertFalse(stopped.active)
        assertFalse(stopped.inflight)
        assertFalse(engine.shouldGrabAndReserve(goodSample, nowMs = 9_000L))
    }
}
