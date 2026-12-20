package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildMedicineAnnouncementTest {

    private val build = BuildMedicineAnnouncement()

    @Test
    fun `valid announces expiry and reassurance`() {
        assertEquals(
            "阿莫西林胶囊，有效期到 2027 年 6 月，可以放心使用。",
            build("阿莫西林胶囊", "2027-06", ExpiryStatus.VALID),
        )
    }

    @Test
    fun `expiring urges priority use`() {
        assertEquals(
            "阿莫西林胶囊，有效期到 2026 年 12 月，快到期了，请优先使用。",
            build("阿莫西林胶囊", "2026-12", ExpiryStatus.EXPIRING),
        )
    }

    @Test
    fun `expired tells not to take`() {
        assertEquals(
            "布洛芬缓释胶囊，有效期到 2026 年 11 月，已经过期，请勿服用。",
            build("布洛芬缓释胶囊", "2026-11", ExpiryStatus.EXPIRED),
        )
    }

    @Test
    fun `unknown asks family to check`() {
        assertEquals(
            "感冒灵颗粒，有效期不清楚，请家人核对。",
            build("感冒灵颗粒", null, ExpiryStatus.UNKNOWN),
        )
    }

    @Test
    fun `full date is spoken with day`() {
        assertEquals(
            "阿司匹林肠溶片，有效期到 2027 年 3 月 15 日，可以放心使用。",
            build("阿司匹林肠溶片", "2027-03-15", ExpiryStatus.VALID),
        )
    }

    @Test
    fun `blank name falls back to generic subject`() {
        assertEquals(
            "这种药，有效期不清楚，请家人核对。",
            build("  ", null, ExpiryStatus.UNKNOWN),
        )
    }
}
