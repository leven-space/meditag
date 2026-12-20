package com.meditag.domain.capture

/**
 * 端侧自动拍照判定阈值（所有指标已归一化到 0..1，纯 Kotlin 可单测）。
 *
 * 阈值保守取向：宁可让老人手动补拍，也不要在太暗/太糊/没对准时自动拍下废片。
 */
data class CaptureConfig(
    val minBrightness: Float = 0.20f,
    val maxBrightness: Float = 0.93f,
    val minSharpness: Float = 0.030f,
    val minDetail: Float = 0.025f,
    val minStability: Float = 0.72f,
    val minTextCoverage: Float = 0.015f,
    /** 连续达标帧数：按约 200ms 采样一次，3 帧 ≈ 0.6s 稳定即拍。 */
    val requiredGoodFrames: Int = 3,
)

/** 单帧取景评估样本（来自取景框 ROI 的亮度平面 + OCR 文本占比）。 */
data class FrameSample(
    /** 画面平均亮度：0 全黑，1 全白。 */
    val brightness: Float,
    /** 清晰度：平均拉普拉斯响应 / 255，越大越锐利。 */
    val sharpness: Float,
    /** 细节占比：有明显边缘梯度的像素比例，判断框里是否真的放了东西。 */
    val detail: Float,
    /** 稳定度：1 完全静止，0 剧烈晃动。 */
    val stability: Float,
    /** OCR 识别到的文字块面积占取景框比例，判断框内是否是有字的药盒面。 */
    val textCoverage: Float,
)

/** 帧不合格的具体原因，由展示层映射成大字提示与语音引导。 */
enum class FrameIssue {
    TOO_DARK,
    TOO_BRIGHT,
    MOVING,
    BLURRY,
    TOO_PLAIN,
    NO_TEXT,
}

/** 自动拍照判定结果。 */
sealed interface CaptureDecision {
    /** 继续调整；[issue] 为 null 表示画面已达标但还需再稳定几帧。 */
    data class Adjusting(val issue: FrameIssue?, val goodStreak: Int) : CaptureDecision

    /** 连续多帧达标，触发自动拍照。 */
    data object Ready : CaptureDecision
}
