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

    /** 只保留置信度达标的字段；低置信度一律置空（含模型读出的追溯码与证据帧）。 */
    private fun filter(candidate: MedicineCandidate): MedicineCandidate {
        val name = candidate.name.takeIf {
            !it.isNullOrBlank() && candidate.nameConfidence >= minConfidence
        }
        val productionDate = candidate.productionDate.takeIf {
            !it.isNullOrBlank() && candidate.productionDateConfidence >= minConfidence
        }
        val expiryDate = candidate.expiryDate.takeIf {
            !it.isNullOrBlank() && candidate.expiryDateConfidence >= minConfidence
        }
        val traceCode = candidate.traceCode.takeIf {
            !it.isNullOrBlank() && candidate.traceCodeConfidence >= minConfidence
        }
        return MedicineCandidate(
            name = name,
            nameConfidence = candidate.nameConfidence,
            productionDate = productionDate,
            productionDateConfidence = candidate.productionDateConfidence,
            expiryDate = expiryDate,
            expiryDateConfidence = candidate.expiryDateConfidence,
            traceCode = traceCode,
            traceCodeConfidence = candidate.traceCodeConfidence,
            nfcUid = candidate.nfcUid,
            // 字段被丢弃时一并清掉证据帧，避免结果页给「未识别」字段标注来源
            nameFrame = candidate.nameFrame.takeIf { name != null },
            productionDateFrame = candidate.productionDateFrame.takeIf { productionDate != null },
            expiryDateFrame = candidate.expiryDateFrame.takeIf { expiryDate != null },
            traceCodeFrame = candidate.traceCodeFrame.takeIf { traceCode != null },
        )
    }

    private companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.5f
    }
}
