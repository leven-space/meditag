package com.meditag.domain.model

/**
 * 识别记录上报（契约 §3.8）：碰一碰 / 视觉 / 兜底三类通道共用一条模型。
 * 云端优先：只发一次实时请求，失败由页面大字提示并给「重试上报」，不写本地待报队列。
 */
data class RecognitionReport(
    val id: String,
    val medicineId: String,
    /** 碰的是哪块板；视觉/兜底建档前可能还没有板，允许为空。 */
    val packId: String? = null,
    /** 只有碰一碰通道有标签 UID。 */
    val nfcUid: String? = null,
    val recognitionMode: RecognitionMode = RecognitionMode.NFC,
    /** 仅视觉候选带置信度（0..1）；nfc / 兜底为 null。 */
    val confidence: Double? = null,
    val resultStatus: ExpiryStatus,
    val deviceId: String,
    /** epoch 秒；null 表示由服务端取当前时间。 */
    val timestampEpoch: Long? = null,
)
