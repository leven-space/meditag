package com.meditag.domain.model

/**
 * 一次识别要上传的一张药盒照片：压缩后的 JPEG 字节 + 所属药盒面。
 * 面信息用于提示词里标注「第 N 张是哪个面」，让模型按面综合判断（缺面时自动跳过）。
 */
class MedicinePhoto(
    val face: MedicineFace,
    val bytes: ByteArray,
)
