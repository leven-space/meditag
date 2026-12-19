package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.RecognitionMode
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import java.time.LocalDate

/** 识别结果：碰一碰后「云端反查板/批次 + 过期判断」的领域输出。 */
data class RecognitionResult(
    val medicine: Medicine,
    val pack: MedicinePack,
    val status: ExpiryStatus,
    /** 该批次共几板（DoD「共 N 板」）。 */
    val packCount: Int,
    val recognitionMode: RecognitionMode = RecognitionMode.NFC,
) {
    /** 碰的是第几板。 */
    val packIndex: Int get() = pack.packIndex
}

/**
 * 碰一碰识别用例（纯 JVM，可单测）：标签 UID → 实时云端反查 → 统一口径算过期状态。
 * 标签未建档抛 [FailureKind.NOT_FOUND]，页面据此自动转「建档」；网络失败抛 NETWORK 供大字重试。
 */
class ResolveByUid(
    private val repository: MedicineRepository,
    private val calculateExpiry: CalculateExpiryStatus = CalculateExpiryStatus(),
) {
    suspend operator fun invoke(uid: String, today: LocalDate = LocalDate.now()): RecognitionResult {
        val normalized = TagUid.normalize(uid)
            ?: throw MedicineRepositoryException("没读到标签信息，请重新贴一下", null, FailureKind.NOT_FOUND)
        if (!TagUid.isValid(normalized)) {
            throw MedicineRepositoryException("标签编号异常，请重新贴一下", null, FailureKind.NOT_FOUND)
        }
        val resolved = repository.resolveByUid(normalized)
            ?: throw MedicineRepositoryException("这个标签还没建档，先给药品建档", null, FailureKind.NOT_FOUND)
        return RecognitionResult(
            medicine = resolved.medicine,
            pack = resolved.pack,
            status = calculateExpiry(resolved.medicine.expiryDate, today),
            packCount = resolved.packCount,
        )
    }
}
