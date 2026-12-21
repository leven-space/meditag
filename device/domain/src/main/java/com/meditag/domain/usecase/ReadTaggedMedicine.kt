package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import java.time.LocalDate

/**
 * 碰一碰读取用例（单机模式，纯 JVM 可单测）：
 * 1. 标签内是自包含载荷 [NfcMedicinePayload] → 直接由载荷还原药品（不依赖本地档案/后台，换机可读）；
 * 2. 否则当作历史标签 UID → 查本地档案反查；未绑定给出明确提示；
 * 3. 统一口径计算过期状态（解析失败 UNKNOWN，绝不放行）。
 */
class ReadTaggedMedicine(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
) {
    suspend operator fun invoke(rawTagContent: String, today: LocalDate = LocalDate.now()): RecognitionResult {
        val raw = rawTagContent.trim()
        if (raw.isEmpty()) throw MedicineRepositoryException(EMPTY_TAG_MESSAGE)
        val payload = NfcMedicinePayload.decode(raw)
        val medicine: Medicine = if (payload != null) {
            payload.toMedicine()
        } else {
            repository.resolveByTagUid(raw)
                ?: throw MedicineRepositoryException("未找到该标签绑定的药品，请先录入并写入标签")
        }
        return RecognitionResult(
            medicine = medicine,
            status = calculateExpiry(medicine.expiryDate, today),
        )
    }

    /** 标签读取结果：还原的药品档案 + 统一口径的过期状态。 */
    data class RecognitionResult(
        val medicine: Medicine,
        val status: ExpiryStatus,
    )

    companion object {
        const val EMPTY_TAG_MESSAGE = "标签里没有药品信息，请重新录入并写入标签"
    }
}
