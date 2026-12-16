package com.meditag.data.scan

/** 扫码采集：只负责拿到码数据，字段解析交给云端 AI（见文档 §3.2）。 */
interface BarcodeScanner {
    /** 返回原始码内容（追溯码一维码 / DataMatrix GS1 串）。 */
    suspend fun scan(): Result<String>
}
