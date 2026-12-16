package com.meditag.domain.model

/** AI 识别出的候选字段（含置信度），未经人工确认，绝不可直接落库。 */
data class MedicineCandidate(
    val name: String? = null,
    val nameConfidence: Float = 0f,
    val productionDate: String? = null,
    val productionDateConfidence: Float = 0f,
    val expiryDate: String? = null,
    val expiryDateConfidence: Float = 0f,
    val traceCode: String? = null,
    val nfcUid: String? = null,
)
