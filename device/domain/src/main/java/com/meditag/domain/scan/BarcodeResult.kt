package com.meditag.domain.scan

/**
 * 端侧读码结果（纯 JVM 模型）。
 *
 * [format] 为 ZXing 的格式名（如 EAN_13 / QR_CODE / CODE_128 / DATA_MATRIX），仅用于排查与提示；
 * [kind] 区分「商品条码」与「药品追溯码」，追溯码优先作为 AI 识别的包装码数据。
 */
data class BarcodeResult(
    val text: String,
    val format: String = "",
    val kind: BarcodeKind = BarcodeKind.PRODUCT_CODE,
)

enum class BarcodeKind {
    /** 69 开头的商品条码等普通包装码。 */
    PRODUCT_CODE,

    /** 20 位药品追溯码或含 GS1 有效期/批号的追溯 DataMatrix。 */
    TRACE_CODE,

    /** 其它二维码/文本码。 */
    OTHER,
}
