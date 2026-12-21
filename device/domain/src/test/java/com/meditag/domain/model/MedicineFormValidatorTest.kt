package com.meditag.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MedicineFormValidatorTest {

    @Test
    fun `valid name and optional dates pass`() {
        assertNull(MedicineFormValidator.validate("阿托伐他汀", null, null))
        assertNull(MedicineFormValidator.validate("阿托伐他汀", "2025-03", "2027-03"))
        assertNull(MedicineFormValidator.validate("阿托伐他汀", "2025-03-15", "2027-03-14"))
    }

    @Test
    fun `blank name is rejected`() {
        assertEquals("药品名称不能为空，请重新录入", MedicineFormValidator.validate("  ", "2025-03", "2027-03"))
    }

    @Test
    fun `malformed or impossible dates are rejected with readable message`() {
        assertEquals(
            "生产日期格式应为 2025-03 或 2025-03-15",
            MedicineFormValidator.validate("药", "2025/03", "2027-03"),
        )
        assertEquals(
            "有效期格式应为 2027-03 或 2027-03-15",
            MedicineFormValidator.validate("药", "2025-03", "2025-02-31"),
        )
    }

    @Test
    fun `expiry before production is rejected`() {
        assertEquals(
            "有效期不能早于生产日期",
            MedicineFormValidator.validate("药", "2027-03", "2026-12"),
        )
    }
}
