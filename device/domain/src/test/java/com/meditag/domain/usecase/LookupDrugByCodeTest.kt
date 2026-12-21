package com.meditag.domain.usecase

import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DrugInfoRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 扫码修复的核心守门：码内日期必填、药名按置信度、查不到药名时不得伪造成功。 */
class LookupDrugByCodeTest {

    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun `GS1 dates and confident name become real prefilled fields`() = runBlocking {
        val repo = FakeRepo(
            DrugInstruction(name = "阿莫西林胶囊", confidence = 0.9f, precautions = "青霉素过敏者禁用"),
        )

        val result = LookupDrugByCode(repo)(
            "(01)06901234567892(11)250315(17)270301(10)B2401",
            today,
        )

        assertEquals("阿莫西林胶囊", result.candidate.name)
        assertEquals("2025-03", result.candidate.productionDate)
        assertEquals("2027-03", result.candidate.expiryDate)
        assertEquals("(01)06901234567892(11)250315(17)270301(10)B2401", result.candidate.traceCode)
        assertEquals(1f, result.candidate.expiryDateConfidence, 0.0001f)
        assertEquals("青霉素过敏者禁用", result.instruction?.precautions)
    }

    @Test
    fun `low confidence name is not prefilled but code and dates survive`() = runBlocking {
        val repo = FakeRepo(DrugInstruction(name = "可能是布洛芬", confidence = 0.3f))

        val result = LookupDrugByCode(repo)("(01)06901234567892(17)270301", today)

        assertNull(result.candidate.name)
        assertEquals("2027-03", result.candidate.expiryDate)
        assertEquals("(01)06901234567892(17)270301", result.candidate.traceCode)
    }

    @Test
    fun `plain product code with no drug info yields code only candidate`() = runBlocking {
        val result = LookupDrugByCode(FakeRepo(null))(" 6901234567890 ", today)

        assertNull(result.candidate.name)
        assertNull(result.candidate.expiryDate)
        assertEquals("6901234567890", result.candidate.traceCode)
        assertNull(result.instruction)
    }

    @Test
    fun `blank code is rejected before any network call`() = runBlocking {
        val error = runCatching { LookupDrugByCode(FakeRepo(failOnCall = true))("  ", today) }
            .exceptionOrNull()

        assertTrue(error is AiRecognitionException)
    }

    private class FakeRepo(
        private val result: DrugInstruction? = null,
        private val failOnCall: Boolean = false,
    ) : DrugInfoRepository {
        override suspend fun lookup(name: String?, code: String?): DrugInstruction? {
            if (failOnCall) error("不应发请求")
            return result
        }
    }
}
