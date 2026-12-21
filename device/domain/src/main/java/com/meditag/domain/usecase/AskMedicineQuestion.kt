package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.MedicineQaRepository

/** 结果页药品知识问答用例：拦截空问题后交给问答仓储。 */
class AskMedicineQuestion(
    private val repository: MedicineQaRepository,
) {
    suspend operator fun invoke(
        question: String,
        context: MedicineQaContext,
        history: List<MedicineQaExchange> = emptyList(),
        onDelta: (String) -> Unit = {},
    ): String {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) throw AiRecognitionException("请先说出您想问的问题")
        return repository.answer(trimmed, context, history, onDelta)
    }
}
