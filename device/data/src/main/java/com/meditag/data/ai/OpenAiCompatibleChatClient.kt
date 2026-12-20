package com.meditag.data.ai

import android.util.Log
import com.meditag.domain.ai.OpenAiResponseParser
import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiRecognitionException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * OpenAI 兼容 Chat Completions 客户端（设备直连，不经过后台）：
 * 图片以 data URL base64 内联到 user 消息，`response_format=json_object` 约束输出 JSON；
 * 失败统一映射为 [AiRecognitionException]（文案面向老人可读），日志只记状态码，绝不打印 Key 或响应正文。
 */
@Singleton
class OpenAiCompatibleChatClient @Inject constructor(
    @Named("llm") private val client: OkHttpClient,
) {

    /** 发送一次多模态对话，返回助手正文；任何失败抛 [AiRecognitionException]。 */
    suspend fun complete(settings: AiSettings, images: List<ByteArray>, prompt: String): String {
        val endpoint = settings.chatEndpoint()
            ?: throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        val requestBody = buildRequestBody(settings, images, prompt)
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("Accept", "application/json")
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(mapIoFailure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val code = response.code
                    val body = response.use { resp ->
                        runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    }
                    if (!continuation.isActive) return
                    if (code !in 200..299) {
                        Log.w(TAG, "AI request failed: HTTP $code")
                        continuation.resumeWithException(mapHttpFailure(code))
                        return
                    }
                    val content = OpenAiResponseParser.extractAssistantContent(body)
                    if (content == null) {
                        Log.w(TAG, "AI response missing assistant content")
                        continuation.resumeWithException(AiRecognitionException("AI 返回内容异常，请重试"))
                    } else {
                        continuation.resume(content)
                    }
                }
            })
        }
    }

    private fun buildRequestBody(settings: AiSettings, images: List<ByteArray>, prompt: String): String {
        val content = buildJsonArray {
            images.forEach { bytes ->
                add(
                    buildJsonObject {
                        put("type", "image_url")
                        put(
                            "image_url",
                            buildJsonObject {
                                put("url", "data:$JPEG_MIME;base64," + Base64.getEncoder().encodeToString(bytes))
                            },
                        )
                    },
                )
            }
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", prompt)
                },
            )
        }
        val temperature = AiSettings.sanitizeTemperature(settings.temperature)
        val maxTokens = AiSettings.sanitizeMaxTokens(settings.maxTokens)
        return buildJsonObject {
            put("model", settings.model.trim())
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", content)
                        },
                    )
                },
            )
            put("temperature", temperature)
            put("max_tokens", maxTokens)
            put("response_format", buildJsonObject { put("type", "json_object") })
        }.toString()
    }

    private fun mapIoFailure(e: IOException): AiRecognitionException = when (e) {
        is SocketTimeoutException, is InterruptedIOException ->
            AiRecognitionException("识别超时，请检查网络后重试", e)
        else -> AiRecognitionException("网络异常，请检查网络后重试", e)
    }

    private fun mapHttpFailure(code: Int): AiRecognitionException = when (code) {
        401, 403 -> AiRecognitionException("AI 密钥无效，请到设置里检查")
        404 -> AiRecognitionException("AI 模型或接口地址不对，请到设置里检查")
        400, 422 -> AiRecognitionException("AI 请求被拒绝，请检查模型设置")
        429 -> AiRecognitionException("识别次数过多，请稍后重试")
        in 500..599 -> AiRecognitionException("识别服务暂时不可用，请重试")
        else -> AiRecognitionException("识别失败($code)，请重试")
    }

    private companion object {
        const val TAG = "MeditagAi"
        const val JPEG_MIME = "image/jpeg"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
