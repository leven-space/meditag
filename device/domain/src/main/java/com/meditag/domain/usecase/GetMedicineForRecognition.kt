package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import java.time.LocalDate

/** 识别结果：碰一碰后「云端查详情 + 过期判断」的领域输出。 */
data class RecognitionResult(
    val medicine: Medicine,
    val status: ExpiryStatus,
)

/**
 * 识别读取用例（纯 JVM，可单测）：读标签 ID → 实时查云端 → 统一口径算过期状态。
 * 云端失败抛出 [MedicineRepositoryException]，由 ViewModel 转成「网络异常，请重试」。
 */
class GetMedicineForRecognition(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
) {
    suspend operator fun invoke(medicineId: String, today: LocalDate = LocalDate.now()): RecognitionResult {
        val medicine = repository.getById(medicineId)
            ?: throw MedicineRepositoryException("未找到该药品信息，请核对标签")
        return RecognitionResult(
            medicine = medicine,
            status = calculateExpiry(medicine.expiryDate, today),
        )
    }
}
