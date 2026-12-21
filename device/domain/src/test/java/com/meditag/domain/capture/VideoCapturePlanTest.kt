package com.meditag.domain.capture

import com.meditag.domain.model.MedicineFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCapturePlanTest {

    @Test
    fun `phases follow hold front rotate hold back and finishing boundaries`() {
        assertEquals(VideoPhase.HOLD_FRONT, VideoCapturePlan.phaseAt(0))
        assertEquals(VideoPhase.HOLD_FRONT, VideoCapturePlan.phaseAt(6_999))
        assertEquals(VideoPhase.ROTATE, VideoCapturePlan.phaseAt(7_000))
        assertEquals(VideoPhase.ROTATE, VideoCapturePlan.phaseAt(15_999))
        assertEquals(VideoPhase.HOLD_BACK, VideoCapturePlan.phaseAt(16_000))
        assertEquals(VideoPhase.HOLD_BACK, VideoCapturePlan.phaseAt(21_999))
        assertEquals(VideoPhase.FINISHING, VideoCapturePlan.phaseAt(22_000))
        assertEquals(22_000L, VideoCapturePlan.TOTAL_MS)
    }

    @Test
    fun `remaining time and progress are relative to current phase`() {
        assertEquals(7_000L, VideoCapturePlan.phaseRemainingMs(0))
        assertEquals(3_000L, VideoCapturePlan.phaseRemainingMs(4_000))
        assertEquals(9_000L, VideoCapturePlan.phaseRemainingMs(7_000))
        assertEquals(0f, VideoCapturePlan.phaseProgress(7_000), 0.001f)
        assertEquals(0.5f, VideoCapturePlan.phaseProgress(11_500), 0.001f)
        assertEquals(0f, VideoCapturePlan.phaseProgress(16_000), 0.001f)
        assertEquals(1f, VideoCapturePlan.phaseProgress(21_999), 0.01f)
        assertEquals(0L, VideoCapturePlan.phaseRemainingMs(22_000))
    }

    @Test
    fun `hold stop window is only the last three seconds of hold phases`() {
        assertFalse("正面准备阶段不算停住倒计时", VideoCapturePlan.inHoldStopWindow(0))
        assertFalse(VideoCapturePlan.inHoldStopWindow(3_999))
        assertTrue("正面最后 3 秒开始倒计时", VideoCapturePlan.inHoldStopWindow(4_000))
        assertTrue(VideoCapturePlan.inHoldStopWindow(6_999))
        assertFalse("旋转阶段没有停住倒计时", VideoCapturePlan.inHoldStopWindow(10_000))
        assertFalse("背面准备阶段不算停住倒计时", VideoCapturePlan.inHoldStopWindow(16_000))
        assertTrue(VideoCapturePlan.inHoldStopWindow(19_000))
        assertTrue(VideoCapturePlan.inHoldStopWindow(21_999))
    }

    @Test
    fun `full video samples six ordered frames covering front rotation and back`() {
        val frames = VideoCapturePlan.sampleFrames(22_000)

        assertEquals(6, frames.size)
        assertEquals(listOf(6_200L, 9_000L, 11_000L, 13_000L, 15_000L, 21_200L), frames.map { it.atMs })
        assertEquals("正面停留", frames.first().label)
        assertEquals("背面停留", frames.last().label)
        assertEquals(MedicineFace.FRONT, frames.first().face)
        assertEquals(MedicineFace.BACK, frames.last().face)
        assertTrue(frames.zipWithNext().all { (a, b) -> a.atMs < b.atMs })
    }

    @Test
    fun `early finish keeps planned frames within recorded duration`() {
        val frames = VideoCapturePlan.sampleFrames(10_000)

        assertEquals(listOf(6_200L, 9_000L), frames.map { it.atMs })
        assertTrue(frames.all { it.atMs <= 10_000 })
    }

    @Test
    fun `very short but usable video falls back to evenly spaced frames`() {
        val frames = VideoCapturePlan.sampleFrames(3_000)

        assertEquals(2, frames.size)
        assertEquals(listOf(1_000L, 2_000L), frames.map { it.atMs })
        assertEquals(listOf("视频画面 1", "视频画面 2"), frames.map { it.label })
    }

    @Test
    fun `video shorter than minimum yields no frames`() {
        assertTrue(VideoCapturePlan.sampleFrames(0).isEmpty())
        assertTrue(VideoCapturePlan.sampleFrames(1_499).isEmpty())
        assertEquals(1, VideoCapturePlan.sampleFrames(1_500).size)
    }
}
