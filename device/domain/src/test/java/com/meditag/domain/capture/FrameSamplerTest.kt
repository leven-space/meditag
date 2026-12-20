package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 取景框帧指标计算：亮度/清晰度/细节/稳定度必须可复现且能区分明显好帧与坏帧。 */
class FrameSamplerTest {

    private fun flat(value: Int, width: Int = 90, height: Int = 60) =
        ByteArray(width * height) { value.toByte() }

    private fun checkerboard(
        width: Int = 90,
        height: Int = 60,
        block: Int = 4,
        dark: Int = 20,
        light: Int = 230,
    ) = ByteArray(width * height) { index ->
        val x = index % width
        val y = index / width
        if ((x / block + y / block) % 2 == 0) light.toByte() else dark.toByte()
    }

    @Test
    fun `flat gray frame has mid brightness zero sharpness and zero detail`() {
        val sample = FrameSampler().sample(flat(128), 90, 60, textCoverage = 0f)

        assertEquals(128f / 255f, sample.brightness, 0.02f)
        assertEquals(0f, sample.sharpness, 0.0001f)
        assertEquals(0f, sample.detail, 0.0001f)
    }

    @Test
    fun `sharp checkerboard frame scores high sharpness and detail`() {
        val sample = FrameSampler().sample(checkerboard(), 90, 60, textCoverage = 0.1f)

        assertTrue("checkerboard sharpness=${sample.sharpness}", sample.sharpness > 0.2f)
        assertTrue("checkerboard detail=${sample.detail}", sample.detail > 0.5f)
        assertEquals(0.1f, sample.textCoverage, 0.0001f)
    }

    @Test
    fun `first frame is treated as still and identical frames stay stable`() {
        val sampler = FrameSampler()
        val frame = checkerboard()

        val first = sampler.sample(frame, 90, 60, 0.1f)
        val second = sampler.sample(frame, 90, 60, 0.1f)

        assertEquals(1f, first.stability, 0.0001f)
        assertEquals(1f, second.stability, 0.0001f)
    }

    @Test
    fun `inverted frame is reported as unstable motion`() {
        val sampler = FrameSampler()
        val light = checkerboard(dark = 20, light = 230)
        val inverted = checkerboard(dark = 230, light = 20)

        sampler.sample(light, 90, 60, 0.1f)
        val moved = sampler.sample(inverted, 90, 60, 0.1f)

        assertTrue("moved stability=${moved.stability}", moved.stability < 0.4f)
    }

    @Test
    fun `reset clears previous frame so next sample is still again`() {
        val sampler = FrameSampler()
        sampler.sample(flat(20), 90, 60, 0f)
        sampler.reset()

        val sample = sampler.sample(flat(230), 90, 60, 0f)

        assertEquals(1f, sample.stability, 0.0001f)
    }

    @Test
    fun `degenerate roi never throws`() {
        val sample = FrameSampler().sample(ByteArray(0), 0, 0, textCoverage = 2f)

        assertEquals(0f, sample.brightness, 0f)
        assertEquals(1f, sample.textCoverage, 0f)
    }
}
