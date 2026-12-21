package com.meditag.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuildExpiryReminderNoticeTest {

    private val build = BuildExpiryReminderNotice()

    @Test
    fun `no risk returns null`() {
        assertNull(build(InventorySummary(total = 3, valid = 3)))
    }

    @Test
    fun `expired and expiring counts are both reported`() {
        val text = build(InventorySummary(total = 5, expired = 2, expiring = 1, valid = 2))
        assertEquals("有 2 种药已过期，1 种快到期，请及时清理和服用", text)
    }

    @Test
    fun `single risk reports corresponding message`() {
        assertEquals("有 1 种药已过期，请勿服用，点开查看", build(InventorySummary(expired = 1)))
        assertEquals("有 2 种药快到期，请优先使用，点开查看", build(InventorySummary(expiring = 2)))
    }
}
