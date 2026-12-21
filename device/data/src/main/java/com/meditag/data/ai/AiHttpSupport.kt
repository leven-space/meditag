package com.meditag.data.ai

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal val AI_JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

internal data class AiHttpResult(val code: Int, val body: String)

/** 构造带 Bearer 鉴权的 AI 请求：有 [jsonBody] 为 POST，否则为 GET。 */
internal fun buildAiRequest(
    url: String,
    apiKey: String,
    accept: String = "application/json",
    jsonBody: String? = null,
): Request {
    val builder = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $apiKey")
        .header("Accept", accept)
    if (jsonBody != null) {
        builder.post(jsonBody.toRequestBody(AI_JSON_MEDIA_TYPE))
    } else {
        builder.get()
    }
    return builder.build()
}

/** 异步执行请求并返回状态码与正文；协程取消时主动取消底层调用。 */
internal suspend fun OkHttpClient.awaitJson(
    request: Request,
    onIoFailure: (IOException) -> Exception,
): AiHttpResult = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { runCatching { call.cancel() } }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(onIoFailure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            val code = response.code
            val body = response.use { resp ->
                runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            }
            if (continuation.isActive) continuation.resume(AiHttpResult(code, body))
        }
    })
}
