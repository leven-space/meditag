package com.meditag.domain.model

/** AI 识别出的候选字段（含置信度），未经人工确认，绝不可直接落库。 */
data class MedicineCandidate(
    val name: String? = null,
    val nameConfidence: Float = 0f,
    val spec: String? = null,
    val specConfidence: Float = 0f,
    val producer: String? = null,
    val producerConfidence: Float = 0f,
    val productionDate: String? = null,
    val productionDateConfidence: Float = 0f,
    val expiryDate: String? = null,
    val expiryDateConfidence: Float = 0f,
    /** 视觉降级模式不产出效期/批次，此处仅为扫码（GS1）候选预留。 */
    val traceCode: String? = null,
) {
    /** 供大字确认页展示「AI 建议药名（可信度 90%）」。 */
    fun nameConfidencePercent(): Int = (nameConfidence * 100).toInt().coerceIn(0, 100)
}
