package com.meditag.data.scan

import com.meditag.domain.scan.BarcodeResult

/**
 * 端侧条码/二维码解码端口：从药盒照片或相机实时帧里读出码文本。
 * 只负责拿到码数据本身，字段归纳交给 AI 模型（见提示词 v3 的包装码数据段）。
 */
interface BarcodeScanner {
    /** 识别成功返回码文本（已去首尾空白），照片里没有可识别的码返回 null；不抛异常。 */
    fun decode(jpeg: ByteArray): String? = decodeDetailed(jpeg)?.text

    /** 带码型/分类的完整结果（区分商品条码与药品追溯码）。 */
    fun decodeDetailed(jpeg: ByteArray): BarcodeResult?

    /**
     * 相机实时帧（Y 平面灰度）解码，避免先编码成 JPEG 的开销。
     * 默认返回 null，由具体实现提供。
     */
    fun decodeLuma(luma: ByteArray, width: Int, height: Int): BarcodeResult? = null
}
