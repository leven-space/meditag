package com.meditag.data.scan

/**
 * 端侧条码/二维码解码端口：从一张药盒照片（JPEG 字节）里读出码文本。
 * 只负责拿到码数据本身，字段归纳交给 AI 模型（见提示词 v3 的包装码数据段）。
 */
interface BarcodeScanner {
    /** 识别成功返回码文本（已去首尾空白），照片里没有可识别的码返回 null；不抛异常。 */
    fun decode(jpeg: ByteArray): String?
}
