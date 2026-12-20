package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.repository.AiRecognitionRepository

/**
 * AI 识别用例（纯 JVM，可单测）：调识别仓储（单机模式=设备直连大模型）→ 过滤低置信度字段 → 返回候选供人工确认。
 *
 * 视觉红线（产品文档 §3.7.4）：confidence < 阈值的字段「认不准就明说」，不预填、不猜。
 * 默认阈值 0.5，与提示词「模糊时 confidence 不得超过 0.5」对齐。
 */
class RecognizeMedicine(
    private val repository: AiRecognitionRepository,
    private val minConfidence: Float = DEFAULT_MIN_CONFIDENCE,
) {
    suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
        filter(repository.recognizeByImage(photos))

    suspend fun recognizeByCode(code: String): MedicineCandidate =
        filter(repository.recognizeByCode(code))

    /** 只保留置信度达标的字段；低置信度一律置空（含模型读出的追溯码）。 */
    private fun filter(candidate: MedicineCandidate): MedicineCandidate = MedicineCandidate(
        name = candidate.name.takeIf {
            !it.isNullOrBlank() && candidate.nameConfidence >= minConfidence
        },
        nameConfidence = candidate.nameConfidence,
        productionDate = candidate.productionDate.takeIf {
            !it.isNullOrBlank() && candidate.productionDateConfidence >= minConfidence
        },
        productionDateConfidence = candidate.productionDateConfidence,
        expiryDate = candidate.expiryDate.takeIf {
            !it.isNullOrBlank() && candidate.expiryDateConfidence >= minConfidence
        },
        expiryDateConfidence = candidate.expiryDateConfidence,
        traceCode = candidate.traceCode.takeIf {
            !it.isNullOrBlank() && candidate.traceCodeConfidence >= minConfidence
        },
        traceCodeConfidence = candidate.traceCodeConfidence,
        nfcUid = candidate.nfcUid,
    )

    private companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.5f
    }
}
