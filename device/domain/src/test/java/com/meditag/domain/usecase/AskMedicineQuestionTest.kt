package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.MedicineQaRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class AskMedicineQuestionTest {

    private val context = MedicineQaContext(name = "阿托伐他汀钙片", today = LocalDate.of(2026, 12, 21))

    @Test
    fun `blank question is rejected without calling repository`() = runBlocking {
        val repo = RecordingRepository()
        val useCase = AskMedicineQuestion(repo)

        try {
            useCase("   ", context)
            fail("空问题应被拒绝")
        } catch (e: AiRecognitionException) {
            assertEquals("请先说出您想问的问题", e.message)
        }
        assertEquals(0, repo.calls)
    }

    @Test
    fun `trimmed question context and history are forwarded to repository`() = runBlocking {
        val repo = RecordingRepository()
        val useCase = AskMedicineQuestion(repo)
        val history = listOf(MedicineQaExchange("这个药怎么吃？", "每天一次，每次一片。"))

        val answer = useCase("  有什么禁忌？ ", context, history)

        assertEquals("建议查看说明书。", answer)
        assertEquals(1, repo.calls)
        assertEquals("有什么禁忌？", repo.lastQuestion)
        assertEquals(context, repo.lastContext)
        assertEquals(history, repo.lastHistory)
    }

    @Test
    fun `stream deltas are forwarded to caller and final answer is returned`() = runBlocking {
        val repo = RecordingRepository()
        val useCase = AskMedicineQuestion(repo)
        val deltas = mutableListOf<String>()

        val answer = useCase("这个药怎么吃？", context, onDelta = { deltas += it })

        assertEquals("建议查看说明书。", answer)
        assertEquals(listOf("建议", "查看", "说明书。"), deltas)
    }

    private class RecordingRepository : MedicineQaRepository {
        var calls = 0
        var lastQuestion: String? = null
        var lastContext: MedicineQaContext? = null
        var lastHistory: List<MedicineQaExchange>? = null

        override suspend fun answer(
            question: String,
            context: MedicineQaContext,
            history: List<MedicineQaExchange>,
            onDelta: (String) -> Unit,
        ): String {
            calls += 1
            lastQuestion = question
            lastContext = context
            lastHistory = history
            listOf("建议", "查看", "说明书。").forEach(onDelta)
            return "建议查看说明书。"
        }
    }
}
