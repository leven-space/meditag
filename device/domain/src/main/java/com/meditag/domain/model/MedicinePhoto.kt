package com.meditag.domain.model

/**
 * 一次识别要上传的一张药盒照片或视频抽帧：压缩后的 JPEG 字节 + 所属药盒面。
 * 面信息用于提示词里标注「第 N 张是哪个面」，让模型按面综合判断（缺面时自动跳过）。
 *
 * 视频引导采集时，[label] 记录该帧在视频中的语义标签（如「正面停留」「旋转中（约 90°）」），
 * [capturedAtMs] 记录视频内时间戳；普通照片这两个字段为空，提示词按面名说明。
 */
class MedicinePhoto(
    val face: MedicineFace,
    val bytes: ByteArray,
    val label: String? = null,
    val capturedAtMs: Long? = null,
)
