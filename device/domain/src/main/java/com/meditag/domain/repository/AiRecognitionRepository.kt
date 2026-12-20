package com.meditag.domain.repository

import com.meditag.domain.model.MedicineCandidate

/**
 * AI 识别仓储（纯领域，不依赖 Android/网络框架）。
 *
 * 云端优先：实现方必须实时调后端 /ai/recognize，失败抛 [AiRecognitionException] 由上层提示重试。
 * 返回的候选未经置信度过滤与人工确认，绝不可直接落库。
 */
interface AiRecognitionRepository {
    /** 上传一张或多张药盒照片（字节），返回候选字段。 */
    suspend fun recognizeByImage(images: List<ByteArray>): MedicineCandidate

    /** 上传条码/GS1 码原始内容，返回候选字段。 */
    suspend fun recognizeByCode(code: String): MedicineCandidate
}

/** AI 识别失败（网络异常/上游 503 无 Key/429 限流），上层显示「识别失败，请重试或手动填写」。 */
class AiRecognitionException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
