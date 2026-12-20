package com.meditag.domain.repository

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto

/**
 * AI 识别仓储（纯领域，不依赖 Android/网络框架）。
 *
 * 当前阶段（单机模式）：实现方在设备端直连多模态大模型；云端模式下才走后端 /ai/recognize。
 * 失败抛 [AiRecognitionException] 由上层提示重试。返回候选未经置信度过滤与人工确认，绝不可直接落库。
 */
interface AiRecognitionRepository {
    /** 上传一张或多张药盒照片（带面标识），返回候选字段。 */
    suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate

    /** 上传条码/GS1 码原始内容，返回候选字段。 */
    suspend fun recognizeByCode(code: String): MedicineCandidate
}

/** AI 识别失败（未配置密钥/网络异常/上游限流/响应异常），上层显示失败原因并提示重试或手动填写。 */
class AiRecognitionException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
