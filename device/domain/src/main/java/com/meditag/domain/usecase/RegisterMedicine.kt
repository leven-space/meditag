package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository

/**
 * 药品入库用例（纯 JVM，可单测）：人工确认候选 → 落库（1 批次 + 1 板 + 关联识别照片）。
 * 返回 packId 供随后写入并绑定 NFC 标签，形成「录入→贴签」闭环。
 * source 默认按候选内容推断（AI 预填 ai_candidate / 纯手工 manual），也可显式覆盖。
 */
class RegisterMedicine(
    private val repository: MedicineRepository,
    private val confirmCandidate: ConfirmCandidate = ConfirmCandidate(),
) {
    suspend operator fun invoke(
        candidate: MedicineCandidate,
        confirmedName: String,
        confirmedProductionDate: String? = null,
        confirmedExpiryDate: String? = null,
        familyId: String? = null,
        source: String? = null,
        photos: List<MedicinePhoto> = emptyList(),
    ): RegisteredMedicine {
        val medicine = confirmCandidate(
            candidate = candidate,
            confirmedName = confirmedName,
            confirmedProductionDate = confirmedProductionDate ?: candidate.productionDate,
            confirmedExpiryDate = confirmedExpiryDate ?: candidate.expiryDate,
            familyId = familyId,
            source = source.orEmpty(),
        )
        return repository.register(medicine, photos)
    }
}
