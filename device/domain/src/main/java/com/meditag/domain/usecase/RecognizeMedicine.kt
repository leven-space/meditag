package com.meditag.domain.usecase

import com.meditag.domain.model.AiRecognizeMode
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException

/**
 * 云端 AI 候选用例（纯 JVM，可单测）：扫码码数据 / 拍照 → 实时请求 `/ai/recognize?mode=`。
 * 铁律：AI 只产出候选，永不直接落库，必须人工大字确认；
 * 失败不缓存、不排队，原样抛出供页面降级提示（视觉通道本版服务端返回 501）。
 */
class RecognizeMedicine(private val repository: MedicineRepository) {

    /** 扫码码数据 → 候选（mode=label）。 */
    suspend fun byCode(rawCode: String?): MedicineCandidate {
        val code = rawCode?.trim().orEmpty()
        if (code.isEmpty()) {
            throw MedicineRepositoryException("没读到码，请重新扫一次", null, FailureKind.NOT_FOUND)
        }
        return repository.recognizeByCode(code, AiRecognizeMode.LABEL)
    }

    /** 拍照 → 视觉候选（mode=vision），只给药名/厂家/规格，不产出效期。 */
    suspend fun byPhoto(jpeg: ByteArray?): MedicineCandidate {
        if (jpeg == null || jpeg.isEmpty()) {
            throw MedicineRepositoryException("没有拍到照片，请重新拍一张", null, FailureKind.NOT_FOUND)
        }
        return repository.recognizeByPhoto(jpeg, AiRecognizeMode.VISION)
    }
}
