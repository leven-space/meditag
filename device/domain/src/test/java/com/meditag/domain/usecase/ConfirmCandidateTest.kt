package com.meditag.domain.usecase

import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.MedicineCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConfirmCandidateTest {

    private val useCase = ConfirmCandidate()
    private val candidate = MedicineCandidate(
        name = "阿莫西林胶囊",
        nameConfidence = 0.9f,
        spec = "0.25g*24粒",
        specConfidence = 0.8f,
        producer = "xx制药",
        producerConfidence = 0.7f,
        productionDate = "2025-03",
        productionDateConfidence = 0.7f,
        expiryDate = "2027-03",
        expiryDateConfidence = 0.6f,
    )

    @Test
    fun `人工确认后生成批次且来源标记为manual`() {
        val medicine = useCase(candidate, confirmedName = "阿莫西林胶囊")

        assertEquals("阿莫西林胶囊", medicine.name)
        assertTrue(medicine.id.isNotBlank())
        assertEquals("manual", medicine.source)
        assertEquals(IdentitySource.MANUAL, medicine.identitySource)
        assertFalse(medicine.needsTag)
        assertNull(medicine.batchNo)
    }

    @Test
    fun `用户可改写AI候选的药名、规格与日期`() {
        val medicine = useCase(
            candidate,
            confirmedName = "  头孢克肟  ",
            confirmedSpec = " 50mg*12片 ",
            confirmedExpiryDate = "2028-01",
        )

        assertEquals("头孢克肟", medicine.name)
        assertEquals("50mg*12片", medicine.spec)
        assertEquals("2028-01", medicine.expiryDate)
    }

    @Test
    fun `批次号与追溯码由扫码候选预填并去空白`() {
        val medicine = useCase(
            candidate,
            confirmedName = "药名",
            confirmedBatchNo = " B2403 ",
            confirmedTraceCode = " 6901234567890 ",
        )

        assertEquals("B2403", medicine.batchNo)
        assertEquals("6901234567890", medicine.traceCode)
    }

    @Test
    fun `建挡来源可标记为碰标签`() {
        val medicine = useCase(candidate, confirmedName = "药名", identitySource = IdentitySource.NFC)

        assertEquals(IdentitySource.NFC, medicine.identitySource)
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
