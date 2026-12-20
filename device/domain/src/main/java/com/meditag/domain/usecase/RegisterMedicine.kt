package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository

/**
 * 药品入库用例（纯 JVM，可单测）：人工确认候选 → 上报云端落库（1 批次 + 1 板）。
 * 返回 packId 供随后写入并绑定 NFC 标签，形成「录入→贴签」闭环。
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
    ): RegisteredMedicine {
        val medicine = confirmCandidate(
            candidate = candidate,
            confirmedName = confirmedName,
            confirmedProductionDate = confirmedProductionDate ?: candidate.productionDate,
            confirmedExpiryDate = confirmedExpiryDate ?: candidate.expiryDate,
            familyId = familyId,
        )
        return repository.register(medicine)
    }
}
