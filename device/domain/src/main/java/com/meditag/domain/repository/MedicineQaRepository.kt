package com.meditag.domain.repository

import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange

/**
 * 药品知识问答端口：根据识别结果与说明书要点回答用户问题（单机模式 = 设备直连大模型）。
 * 失败统一抛 [AiRecognitionException]（面向老人可读文案）。
 */
interface MedicineQaRepository {
    /**
     * 流式回答：模型每产出一段增量文本就回调 [onDelta]，全部结束后返回完整回答。
     * 实现方需保证 [onDelta] 按生成顺序调用；失败统一抛 [AiRecognitionException]。
     */
    suspend fun answer(
        question: String,
        context: MedicineQaContext,
        history: List<MedicineQaExchange> = emptyList(),
        onDelta: (String) -> Unit = {},
    ): String
}
