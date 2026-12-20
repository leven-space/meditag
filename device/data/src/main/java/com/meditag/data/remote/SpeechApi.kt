package com.meditag.data.remote

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * 长耗时接口：语音合成音频流。
 * 使用独立的 AI OkHttp client（更长超时），避免与普通查询互相拖累。
 */
interface SpeechApi {

    /** 语音播报：播报文本交给后台的 DashScope 代理合成，返回音频字节（AI Key 不下发设备）。 */
    @Streaming
    @GET("api/v1/speech")
    suspend fun speech(@Query("text") text: String): ResponseBody
}
