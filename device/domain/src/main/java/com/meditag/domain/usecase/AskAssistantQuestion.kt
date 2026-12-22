package com.meditag.domain.usecase

import com.meditag.domain.model.AssistantExchange
import com.meditag.domain.model.AssistantPageContext
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AssistantRepository

/** 全局助手问答用例：拦截空问题后交给助手问答仓储。 */
class AskAssistantQuestion(
    private val repository: AssistantRepository,
) {
    suspend operator fun invoke(
        question: String,
        context: AssistantPageContext,
        history: List<AssistantExchange> = emptyList(),
        onDelta: (String) -> Unit = {},
    ): String {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) throw AiRecognitionException("请先说出您想问的问题")
        return repository.answer(trimmed, context, history, onDelta)
    }
}
