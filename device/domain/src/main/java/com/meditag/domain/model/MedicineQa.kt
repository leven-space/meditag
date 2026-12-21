package com.meditag.domain.model

import java.time.LocalDate

/**
 * 结果页药品知识问答上下文：当前识别到的药品信息 + 实时查到的说明书要点。
 * 只用于当次问答提示词，不落盘、不上报。
 */
data class MedicineQaContext(
    val name: String,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val traceCode: String? = null,
    val instruction: DrugInstruction? = null,
    val fromVideo: Boolean = false,
    val today: LocalDate = LocalDate.now(),
)

/** 一轮问答历史（用于多轮追问时给模型参考）。 */
data class MedicineQaExchange(
    val question: String,
    val answer: String,
)
