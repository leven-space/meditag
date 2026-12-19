package com.meditag.data.scan

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 扫码采集：只负责拿到原始码数据，字段解析交给云端 AI（契约 §3.11）。
 * 实现方不得做离线码库匹配，也不得把码数据落本地。
 */
interface BarcodeScanner {
    /** 返回原始码内容（追溯码一维码 / DataMatrix GS1 串）；取消或读不到返回 [Result.failure]。 */
    suspend fun scan(): Result<String>
}

/**
 * 扫码能力的宿主注入点：相机与 Activity 结果回调只能由 app 层提供
 * （zxing `ScanContract`），data 层只负责把回调桥接成可挂起的 [BarcodeScanner.scan]。
 */
fun interface ScanRequester {
    /** 请求一次扫码；用户取消时回调 null。 */
    fun requestScan(onResult: (String?) -> Unit)
}

/**
 * 扫码采集实现（T3.4）：拿到的原始码数据交给云端 AI 出候选（契约 §3.11），
 * 本类不做字段解析、不做离线识别；取消/失败返回 [Result.failure]。
 */
class BarcodeScannerImpl(private val requester: ScanRequester) : BarcodeScanner {

    override suspend fun scan(): Result<String> = suspendCancellableCoroutine { cont ->
        requester.requestScan { raw ->
            if (!cont.isActive) return@requestScan
            val code = raw?.trim()
            cont.resume(
                if (code.isNullOrEmpty()) {
                    Result.failure(ScanCancelledException())
                } else {
                    Result.success(code)
                },
            )
        }
    }
}

/** 用户没扫就退出相机：页面静默回到建档页，不当作错误。 */
class ScanCancelledException : Exception("已取消扫码")
