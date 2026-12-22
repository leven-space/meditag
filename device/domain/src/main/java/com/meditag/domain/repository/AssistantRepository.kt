package com.meditag.domain.repository

import com.meditag.domain.model.AssistantExchange
import com.meditag.domain.model.AssistantPageContext

/**
 * 全局语音助手问答端口：基于当前页面上下文与多轮历史回答用户问题（单机模式 = 设备直连大模型）。
 * 失败统一抛 [AiRecognitionException]（面向老人可读文案）。
 */
interface AssistantRepository {
    /**
     * 流式回答：模型每产出一段增量文本就回调 [onDelta]，全部结束后返回完整回答。
     * 实现方需保证 [onDelta] 按生成顺序调用；失败统一抛 [AiRecognitionException]。
     */
    suspend fun answer(
        question: String,
        context: AssistantPageContext,
        history: List<AssistantExchange> = emptyList(),
        onDelta: (String) -> Unit = {},
    ): String
}
