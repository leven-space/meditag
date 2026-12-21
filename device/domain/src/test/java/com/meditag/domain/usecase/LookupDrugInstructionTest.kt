package com.meditag.domain.usecase

import com.meditag.domain.ai.DrugInstructionPrompt
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DrugInfoRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 查说明书用例 + 提示词安全约束。 */
class LookupDrugInstructionTest {

    @Test
    fun `blank name and code never call repository`() = runBlocking {
        val useCase = LookupDrugInstruction(FakeDrugInfoRepository { _, _ -> error("不应调用") })

        val result = runCatching { useCase("  ", null) }.exceptionOrNull()

        assertTrue(result is AiRecognitionException)
    }

    @Test
    fun `trims inputs and returns instruction`() = runBlocking {
        var receivedName: String? = null
        var receivedCode: String? = null
        val repo = FakeDrugInfoRepository { name, code ->
            receivedName = name
            receivedCode = code
            DrugInstruction(name = "布洛芬缓释胶囊", confidence = 0.9f, precautions = "饭后服用")
        }
        val result = LookupDrugInstruction(repo)("  ", " 6901234567890 ")

        assertNull(receivedName)
        assertEquals("6901234567890", receivedCode)
        assertEquals("布洛芬缓释胶囊", result?.name)
    }

    @Test
    fun `empty instruction is treated as not found`() = runBlocking {
        val useCase = LookupDrugInstruction(FakeDrugInfoRepository { _, _ -> DrugInstruction(confidence = 0f) })

        assertNull(useCase("布洛芬", null))
    }

    @Test
    fun `prompt demands JSON and forbids fabrication with code only`() {
        val prompt = DrugInstructionPrompt.build(
            code = "81234567890123456789",
            today = LocalDate.of(2026, 12, 21),
        )

        assertTrue(prompt.contains("JSON"))
        assertTrue(prompt.contains("81234567890123456789"))
        assertTrue(prompt.contains("（未提供）"))
        assertTrue(prompt.contains("绝不编造"))
        assertTrue(prompt.contains("不要给具体剂量数字"))
        assertTrue(prompt.contains("2026-12-21"))
    }

    private class FakeDrugInfoRepository(
        private val onLookup: (String?, String?) -> DrugInstruction?,
    ) : DrugInfoRepository {
        override suspend fun lookup(name: String?, code: String?): DrugInstruction? = onLookup(name, code)
    }
}
