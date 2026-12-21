package com.meditag.domain.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 补光灯决策：连续暗帧才开、补光后不震荡、手动覆盖优先、退出关灯。 */
class TorchDecisionTest {

    @Test
    fun `auto turns on only after consecutive dark frames`() {
        val decision = TorchDecision()

        assertFalse(decision.onBrightness(0.10f, 0L))
        assertFalse(decision.onBrightness(0.12f, 200L))
        assertTrue(decision.onBrightness(0.11f, 400L))
        assertTrue(decision.torchOn)
    }

    @Test
    fun `a bright frame resets the dark streak`() {
        val decision = TorchDecision()

        decision.onBrightness(0.10f, 0L)
        decision.onBrightness(0.60f, 200L)
        assertFalse(decision.onBrightness(0.10f, 400L))
        assertFalse(decision.onBrightness(0.10f, 600L))
        assertTrue(decision.onBrightness(0.10f, 800L))
    }

    @Test
    fun `auto never turns off when torch light brightens the frame`() {
        val decision = TorchDecision()
        repeat(3) { decision.onBrightness(0.10f, it * 200L) }

        repeat(10) { assertFalse(decision.onBrightness(0.9f, 1_000L + it * 200L)) }

        assertTrue(decision.torchOn)
    }

    @Test
    fun `manual off wins over auto and auto resumes only when reselected`() {
        val decision = TorchDecision()
        repeat(3) { decision.onBrightness(0.10f, it * 200L) }

        assertTrue(decision.setMode(TorchMode.MANUAL_OFF, 1_000L))
        assertFalse(decision.torchOn)
        repeat(5) { assertFalse(decision.onBrightness(0.05f, 2_000L + it * 200L)) }
        assertFalse(decision.torchOn)

        decision.setMode(TorchMode.AUTO, 4_000L)
        repeat(3) { decision.onBrightness(0.05f, 5_000L + it * 200L) }
        assertTrue(decision.torchOn)
    }

    @Test
    fun `manual on works in bright light`() {
        val decision = TorchDecision()

        assertTrue(decision.setMode(TorchMode.MANUAL_ON, 0L))
        assertTrue(decision.torchOn)
        repeat(4) { assertFalse(decision.onBrightness(0.9f, 500L + it * 200L)) }
    }

    @Test
    fun `cooldown prevents rapid switching`() {
        val decision = TorchDecision()
        assertTrue(decision.setMode(TorchMode.MANUAL_ON, 0L))
        assertTrue(decision.setMode(TorchMode.MANUAL_OFF, 100L))
        decision.setMode(TorchMode.AUTO, 200L)
        repeat(3) { decision.onBrightness(0.05f, 300L + it * 200L) }
        assertFalse(decision.torchOn)
        assertTrue(decision.onBrightness(0.05f, 2_000L))
    }

    @Test
    fun `stop turns torch off and resets mode`() {
        val decision = TorchDecision()
        decision.setMode(TorchMode.MANUAL_ON, 0L)

        assertTrue(decision.stop(1_000L))
        assertFalse(decision.torchOn)
        assertEquals(TorchMode.AUTO, decision.mode)
    }
}
