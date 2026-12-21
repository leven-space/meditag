package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.repository.MedicineRepository

/**
 * 药品入库用例（纯 JVM，可单测）：人工确认候选 → 落库一盒（并入已有药组或新建药组 + 关联识别照片）。
 * 返回带药组与批次（含药板槽位）的结果，供随后写标签并绑定 NFC 标签，形成「录入→贴签」闭环。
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
        source: String? = null,
        photos: List<MedicinePhoto> = emptyList(),
    ): RegisteredPack {
        val input = confirmCandidate(
            candidate = candidate,
            confirmedName = confirmedName,
            confirmedProductionDate = confirmedProductionDate ?: candidate.productionDate,
            confirmedExpiryDate = confirmedExpiryDate ?: candidate.expiryDate,
            source = source.orEmpty(),
        )
        return repository.registerPack(input, photos)
    }
}
