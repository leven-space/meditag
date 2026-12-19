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
    /** 候选来源（契约 §3.11）：ai_candidate（码/包装）或 vision_candidate（视觉降级）。 */
    val source: String? = null,
) {
    /** 供大字确认页展示「AI 建议药名（可信度 90%）」。 */
    fun nameConfidencePercent(): Int = (nameConfidence * 100).toInt().coerceIn(0, 100)

    /** 是否来自视觉通道：建档上报识别记录时据此区分 vision 与 fallback。 */
    val fromVision: Boolean get() = source == SOURCE_VISION_CANDIDATE

    companion object {
        const val SOURCE_AI_CANDIDATE = "ai_candidate"
        const val SOURCE_VISION_CANDIDATE = "vision_candidate"
    }
}

/** 云端识别模式（契约 §3.11 `?mode=`）：label=码/包装识别，vision=视觉降级认药（M1 预留）。 */
enum class AiRecognizeMode(val wire: String) {
    LABEL("label"),
    VISION("vision"),
}
