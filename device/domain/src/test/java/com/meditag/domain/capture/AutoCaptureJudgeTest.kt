package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自动拍照判定：必须连续达标才 Ready，任一指标不达标立即清零并给出具体原因。 */
class AutoCaptureJudgeTest {

    private val good = FrameSample(
        brightness = 0.5f,
        sharpness = 0.2f,
        detail = 0.3f,
        stability = 0.95f,
        textCoverage = 0.1f,
    )

    @Test
    fun `ready only after required consecutive good frames`() {
        val judge = AutoCaptureJudge(CaptureConfig(requiredGoodFrames = 3))

        val first = judge.evaluate(good)
        val second = judge.evaluate(good)
        val third = judge.evaluate(good)

        assertEquals(CaptureDecision.Adjusting(issue = null, goodStreak = 1), first)
        assertEquals(CaptureDecision.Adjusting(issue = null, goodStreak = 2), second)
        assertEquals(CaptureDecision.Ready, third)
    }

    @Test
    fun `bad frame resets streak and reports the primary issue`() {
        val judge = AutoCaptureJudge(CaptureConfig(requiredGoodFrames = 3))

        judge.evaluate(good)
        judge.evaluate(good)
        val blurry = judge.evaluate(good.copy(sharpness = 0.001f))
        val again = judge.evaluate(good)

        assertEquals(CaptureDecision.Adjusting(issue = FrameIssue.BLURRY, goodStreak = 0), blurry)
        assertEquals(CaptureDecision.Adjusting(issue = null, goodStreak = 1), again)
    }

    @Test
    fun `each bad dimension maps to its own issue`() {
        val judge = AutoCaptureJudge(CaptureConfig())

        assertEquals(FrameIssue.TOO_DARK, judge.issueOf(good.copy(brightness = 0.05f)))
        assertEquals(FrameIssue.TOO_BRIGHT, judge.issueOf(good.copy(brightness = 0.99f)))
        assertEquals(FrameIssue.MOVING, judge.issueOf(good.copy(stability = 0.3f)))
        assertEquals(FrameIssue.BLURRY, judge.issueOf(good.copy(sharpness = 0.005f)))
        assertEquals(FrameIssue.TOO_PLAIN, judge.issueOf(good.copy(detail = 0.001f)))
        assertEquals(FrameIssue.NO_TEXT, judge.issueOf(good.copy(textCoverage = 0f)))
        assertEquals(null, judge.issueOf(good))
    }

    @Test
    fun `ready cycle restarts after triggering`() {
        val judge = AutoCaptureJudge(CaptureConfig(requiredGoodFrames = 2))
        judge.evaluate(good)
        assertEquals(CaptureDecision.Ready, judge.evaluate(good))

        assertTrue(judge.evaluate(good) is CaptureDecision.Adjusting)
        assertEquals(CaptureDecision.Ready, judge.evaluate(good))
    }
}
