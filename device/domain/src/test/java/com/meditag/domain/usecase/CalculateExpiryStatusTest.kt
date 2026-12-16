package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CalculateExpiryStatusTest {
    private val calc = CalculateExpiryStatus()
    private val today = LocalDate.of(2026, 12, 16)

    @Test
    fun `expired when month end before today`() {
        assertEquals(ExpiryStatus.EXPIRED, calc("2026-11", today))
    }

    @Test
    fun `expiring within 90 days`() {
        assertEquals(ExpiryStatus.EXPIRING, calc("2026-12", today))
    }

    @Test
    fun `valid beyond 90 days`() {
        assertEquals(ExpiryStatus.VALID, calc("2027-06", today))
    }

    @Test
    fun `unknown when missing or malformed`() {
        assertEquals(ExpiryStatus.UNKNOWN, calc(null, today))
        assertEquals(ExpiryStatus.UNKNOWN, calc("bad", today))
    }
}
