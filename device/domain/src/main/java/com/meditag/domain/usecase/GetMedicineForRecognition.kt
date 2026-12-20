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
 * 识别读取用例（纯 JVM，可单测）：读标签 UID → 实时调云端解析 → 统一口径算过期状态。
 * 标签只存自身 UID，药名/效期一律实时从云端取（不做本地缓存、不做补报）。
 * 云端失败抛出 [MedicineRepositoryException]，由 ViewModel 转成「网络异常，请重试」。
 */
class GetMedicineForRecognition(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
) {
    suspend operator fun invoke(tagUid: String, today: LocalDate = LocalDate.now()): RecognitionResult {
        val medicine = repository.resolveByTagUid(tagUid)
            ?: throw MedicineRepositoryException("未找到该标签绑定的药品，请先录入并写入标签")
        return RecognitionResult(
            medicine = medicine,
            status = calculateExpiry(medicine.expiryDate, today),
        )
    }
}
