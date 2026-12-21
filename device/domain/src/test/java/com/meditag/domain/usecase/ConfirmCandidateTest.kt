package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConfirmCandidateTest {

    private val useCase = ConfirmCandidate()
    private val candidate = MedicineCandidate(
        name = "阿莫西林胶囊",
        nameConfidence = 0.9f,
        expiryDate = "2027-03",
        expiryDateConfidence = 0.6f,
        traceCode = "81234567890123456789",
    )

    @Test
    fun `人工确认后生成一盒输入且来源标记为ai_candidate`() {
        val input = useCase(candidate, confirmedName = "阿莫西林胶囊")

        assertEquals("阿莫西林胶囊", input.name)
        assertEquals("ai_candidate", input.source)
        assertEquals("81234567890123456789", input.traceCode)
    }

    @Test
    fun `空候选视为纯手工录入标记manual`() {
        val input = useCase(MedicineCandidate(), confirmedName = "手工输入药名")

        assertEquals("manual", input.source)
    }

    @Test
    fun `显式指定来源时覆盖推断值`() {
        val input = useCase(candidate, confirmedName = "阿莫西林胶囊", source = "manual")

        assertEquals("manual", input.source)
    }

    @Test
    fun `用户可改写AI候选的药名与日期`() {
        val input = useCase(
            candidate,
            confirmedName = "  头孢克肟  ",
            confirmedExpiryDate = "2028-01",
        )

        assertEquals("头孢克肟", input.name)
        assertEquals("2028-01", input.expiryDate)
    }

    @Test
    fun `药名为空时拒绝落库`() {
        try {
            useCase(candidate, confirmedName = "   ")
            fail("应拒绝空药名")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("不能为空"))
        }
    }

    @Test
    fun `过期日期留空时保存为null由识别端标UNKNOWN`() {
        val input = useCase(candidate, confirmedName = "药名", confirmedExpiryDate = "  ")

        assertNull(input.expiryDate)
    }
}
