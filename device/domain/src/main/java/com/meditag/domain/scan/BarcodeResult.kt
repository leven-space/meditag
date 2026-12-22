package com.meditag.domain.scan

import com.meditag.domain.model.NormPoint

/**
 * 端侧读码结果（纯 JVM 模型）。
 *
 * [format] 为 ZXing 的格式名（如 EAN_13 / QR_CODE / CODE_128 / DATA_MATRIX），仅用于排查与提示；
 * [kind] 区分「商品条码」与「药品追溯码」，追溯码优先作为 AI 识别的包装码数据。
 * [points] 为码角点在**原始分析帧（未旋转 sensor 帧）**上的归一化坐标，可能为空（旧路径/OCR）；
 * 可用于主体种子（码在包装盒/板上，角点外扩即包装近似区域）与动态框纠偏。
 */
data class BarcodeResult(
    val text: String,
    val format: String = "",
    val kind: BarcodeKind = BarcodeKind.PRODUCT_CODE,
    val points: List<NormPoint> = emptyList(),
)

enum class BarcodeKind {
    /** 69 开头的商品条码等普通包装码。 */
    PRODUCT_CODE,

    /** 20 位药品追溯码或含 GS1 有效期/批号的追溯 DataMatrix。 */
    TRACE_CODE,

    /** 其它二维码/文本码。 */
    OTHER,
}
