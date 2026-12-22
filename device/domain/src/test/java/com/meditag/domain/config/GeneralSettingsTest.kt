package com.meditag.domain.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralSettingsTest {

    @Test
    fun `defaults are safe and within bounds`() {
        val settings = GeneralSettings()

        assertEquals(9, settings.reminderHour)
        assertEquals(0, settings.reminderMinute)
        assertEquals(1.0f, settings.speechRate, 0.0001f)
        assertEquals(GeneralSettings.DEFAULT_VOICE_ID, settings.voiceId)
        assertEquals(9 * 60, settings.reminderMinuteOfDay)
    }

    @Test
    fun `sanitized clamps reminder time into one day`() {
        val settings = GeneralSettings(reminderHour = 27, reminderMinute = 99).sanitized()

        assertEquals(23, settings.reminderHour)
        assertEquals(59, settings.reminderMinute)
        assertEquals(23 * 60 + 59, settings.reminderMinuteOfDay)
    }

    @Test
    fun `sanitized clamps negative reminder time to zero`() {
        val settings = GeneralSettings(reminderHour = -3, reminderMinute = -12).sanitized()

        assertEquals(0, settings.reminderHour)
        assertEquals(0, settings.reminderMinute)
    }

    @Test
    fun `speech rate is clamped and snapped to step`() {
        val tooSlow = GeneralSettings(speechRate = 0.1f).sanitized()
        val tooFast = GeneralSettings(speechRate = 3f).sanitized()
        val snapped = GeneralSettings(speechRate = 1.03f).sanitized()

        assertEquals(GeneralSettings.MIN_SPEECH_RATE, tooSlow.speechRate, 0.0001f)
        assertEquals(GeneralSettings.MAX_SPEECH_RATE, tooFast.speechRate, 0.0001f)
        // 1.03 最近的 0.05 刻度是 1.05
        assertEquals(1.05f, snapped.speechRate, 0.0001f)
    }

    @Test
    fun `non finite speech rate falls back to default`() {
        val settings = GeneralSettings(speechRate = Float.NaN).sanitized()

        assertEquals(GeneralSettings.DEFAULT_SPEECH_RATE, settings.speechRate, 0.0001f)
    }

    @Test
    fun `unknown voice falls back to default while known voice kept`() {
        val unknown = GeneralSettings(voiceId = "not-a-real-voice").sanitized()
        val known = GeneralSettings(voiceId = "longcheng_v2").sanitized()

        assertEquals(GeneralSettings.DEFAULT_VOICE_ID, unknown.voiceId)
        assertEquals("longcheng_v2", known.voiceId)
        assertTrue(GeneralSettings.KNOWN_VOICES.any { it.id == GeneralSettings.DEFAULT_VOICE_ID })
    }

    @Test
    fun `formatHourMinute pads both fields and clamps`() {
        assertEquals("09:05", GeneralSettings.formatHourMinute(9, 5))
        assertEquals("00:00", GeneralSettings.formatHourMinute(-1, -1))
        assertEquals("23:59", GeneralSettings.formatHourMinute(99, 99))
    }

    @Test
    fun `sanitize is idempotent`() {
        val once = GeneralSettings(speechRate = 1.37f, voiceId = "weird").sanitized()
        val twice = once.sanitized()

        assertEquals(once, twice)
        assertNotEquals("weird", twice.voiceId)
    }
}
