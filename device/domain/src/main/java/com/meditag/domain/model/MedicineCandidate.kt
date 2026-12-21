package com.meditag.domain.model

/**
 * AI 识别出的候选字段（含置信度），未经人工确认，绝不可直接落库。
 * 每个字段独立置信度（[MedicineCandidate] 的 `xxxConfidence`）：
 * 低于阈值的字段由 RecognizeMedicine 丢弃，做到「认不准就明说，不预填」。
 */
data class MedicineCandidate(
    val name: String? = null,
    val nameConfidence: Float = 0f,
    val productionDate: String? = null,
    val productionDateConfidence: Float = 0f,
    val expiryDate: String? = null,
    val expiryDateConfidence: Float = 0f,
    val traceCode: String? = null,
    /** 追溯码置信度：默认 1（硬件扫码得到的码本身可信），模型读出的码按模型给出的置信度。 */
    val traceCodeConfidence: Float = 1f,
    val nfcUid: String? = null,
    /**
     * 各字段的证据画面序号（从 1 开始，对应上传图片顺序；null 表示模型未给出或来自端侧扫码）。
     * 仅用于结果页「AI 标注」展示，不参与入库。
     */
    val nameFrame: Int? = null,
    val productionDateFrame: Int? = null,
    val expiryDateFrame: Int? = null,
    val traceCodeFrame: Int? = null,
)
