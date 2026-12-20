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
        nfcUid = "04A1B2",
    )

    @Test
    fun `人工确认后生成药品且来源标记为ai_candidate`() {
        val medicine = useCase(candidate, confirmedName = "阿莫西林胶囊")

        assertEquals("阿莫西林胶囊", medicine.name)
        assertTrue(medicine.id.isNotBlank())
        assertEquals("ai_candidate", medicine.source)
        assertEquals("04A1B2", medicine.nfcUid)
    }

    @Test
    fun `空候选视为纯手工录入标记manual`() {
        val medicine = useCase(MedicineCandidate(), confirmedName = "手工输入药名")

        assertEquals("manual", medicine.source)
    }

    @Test
    fun `显式指定来源时覆盖推断值`() {
        val medicine = useCase(candidate, confirmedName = "阿莫西林胶囊", source = "manual")

        assertEquals("manual", medicine.source)
    }

    @Test
    fun `用户可改写AI候选的药名与日期`() {
        val medicine = useCase(
            candidate,
            confirmedName = "  头孢克肟  ",
            confirmedExpiryDate = "2028-01",
        )

        assertEquals("头孢克肟", medicine.name)
        assertEquals("2028-01", medicine.expiryDate)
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
        val medicine = useCase(candidate, confirmedName = "药名", confirmedExpiryDate = "  ")

        assertNull(medicine.expiryDate)
    }
}
