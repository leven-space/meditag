package com.meditag.data.ai

import android.util.Log
import com.meditag.domain.ai.OpenAiDiagnostics
import com.meditag.domain.ai.OpenAiResponseParser
import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiRecognitionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
 * - 图片识别：图片以 data URL base64 内联到 user 消息，`response_format=json_object` 约束输出 JSON；
 * - 纯文本问答：多轮 messages（system/user/assistant），关闭思考并限制输出长度，回答口语化短句；
 * 失败统一映射为 [AiRecognitionException]（文案面向老人可读），日志只记状态码，绝不打印 Key 或响应正文。
 */
@Singleton
class OpenAiCompatibleChatClient @Inject constructor(
    @Named("llm") private val client: OkHttpClient,
) {

    /** 发送一次多模态对话，返回助手正文；任何失败抛 [AiRecognitionException]。 */
    suspend fun complete(settings: AiSettings, images: List<ByteArray>, prompt: String): String {
        val requestBody = buildImageRequestBody(settings, images, prompt)
        return execute(settings, requestBody)
    }

    /**
     * 发送一次纯文本多轮对话（结果页知识问答），不要求 JSON 输出。
     * 默认关闭深度思考、限制 512 tokens，避免老人等待过久或回答过长。
     */
    suspend fun completeChat(
        settings: AiSettings,
        messages: List<ChatMessage>,
        maxTokens: Int = QA_MAX_TOKENS,
        temperature: Float = QA_TEMPERATURE,
        enableThinking: Boolean = false,
    ): String {
        val requestBody = buildChatRequestBody(settings, messages, maxTokens, temperature, enableThinking)
        return execute(settings, requestBody)
    }

    /**
     * 流式纯文本多轮对话：请求体带 `stream: true`，逐行解析 SSE `data:` 中的
     * `choices[0].delta.content` 增量并回调 [onDelta]，全部结束后返回完整回答。
     * 协程取消时主动取消底层 HTTP 调用，避免旧回答继续回写。
     */
    suspend fun completeChatStream(
        settings: AiSettings,
        messages: List<ChatMessage>,
        maxTokens: Int = QA_MAX_TOKENS,
        temperature: Float = QA_TEMPERATURE,
        enableThinking: Boolean = false,
        onDelta: (String) -> Unit,
    ): String {
        val endpoint = settings.chatEndpoint()
            ?: throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        val requestBody = buildChatRequestBody(
            settings,
            messages,
            maxTokens,
            temperature,
            enableThinking,
            stream = true,
        )
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("Accept", "text/event-stream")
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return withContext(Dispatchers.IO) {
            val call = client.newCall(request)
            val cancellationHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { call.cancel() }
            }
            try {
                val response = try {
                    call.execute()
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    throw mapIoFailure(e)
                }
                response.use { resp ->
                    val code = resp.code
                    if (code !in 200..299) {
                        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        val detail = OpenAiResponseParser.extractErrorMessage(body)
                            ?.let { OpenAiDiagnostics.sanitize(it) }?.take(120)
                        Log.w(TAG, "AI stream failed: HTTP $code${detail?.let { ", upstream=$it" }.orEmpty()}")
                        throw mapHttpFailure(code)
                    }
                    val source = resp.body?.source()
                        ?: throw AiRecognitionException("AI 返回内容异常，请重试")
                    val content = StringBuilder()
                    var finishReason: String? = null
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = try {
                            source.readUtf8Line()
                        } catch (e: IOException) {
                            currentCoroutineContext().ensureActive()
                            throw mapIoFailure(e)
                        } ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val payload = trimmed.removePrefix("data:").trim()
                        if (payload.isEmpty()) continue
                        if (payload == "[DONE]") break
                        OpenAiResponseParser.extractErrorMessage(payload)?.let { upstream ->
                            Log.w(TAG, "AI stream error chunk: ${OpenAiDiagnostics.sanitize(upstream).take(120)}")
                            throw AiRecognitionException("AI 回答失败，请重试")
                        }
                        OpenAiResponseParser.extractFinishReason(payload)?.let { finishReason = it }
                        val delta = OpenAiResponseParser.extractStreamDelta(payload)
                        if (!delta.isNullOrEmpty()) {
                            content.append(delta)
                            onDelta(delta)
                        }
                    }
                    Log.i(TAG, "AI stream finished: finish=$finishReason, content=${content.length} chars")
                    if (finishReason == "length") {
                        Log.w(TAG, "AI stream truncated: content=${content.length} chars")
                        throw AiRecognitionException("AI 回答被截断，请调大「最大输出」或关闭「深度思考」")
                    }
                    content.toString()
                }
            } finally {
                cancellationHandle?.dispose()
            }
        }
    }

    private suspend fun execute(settings: AiSettings, requestBody: String): String {
        val endpoint = settings.chatEndpoint()
            ?: throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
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
                        val detail = OpenAiResponseParser.extractErrorMessage(body)
                            ?.let { OpenAiDiagnostics.sanitize(it) }?.take(120)
                        Log.w(TAG, "AI request failed: HTTP $code${detail?.let { ", upstream=$it" }.orEmpty()}")
                        continuation.resumeWithException(mapHttpFailure(code))
                        return
                    }
                    val diagnostics = OpenAiResponseParser.diagnostics(body)
                    Log.i(
                        TAG,
                        "AI response: finish=${diagnostics.finishReason}, " +
                            "content=${diagnostics.contentLength} chars",
                    )
                    if (diagnostics.finishReason == "length") {
                        Log.w(TAG, "AI response truncated: ${diagnostics.preview}")
                        continuation.resumeWithException(
                            AiRecognitionException("AI 回答被截断，请调大「最大输出」或关闭「深度思考」"),
                        )
                        return
                    }
                    val content = OpenAiResponseParser.extractAssistantContent(body)
                    if (content == null) {
                        Log.w(TAG, "AI response missing assistant content: ${diagnostics.preview}")
                        continuation.resumeWithException(AiRecognitionException("AI 返回内容异常，请重试"))
                    } else {
                        continuation.resume(content)
                    }
                }
            })
        }
    }

    /** 纯文本多轮对话请求体（internal 便于单测锁定「无 JSON 模式 / 关闭思考 / 限长」）。 */
    internal fun buildChatRequestBody(
        settings: AiSettings,
        messages: List<ChatMessage>,
        maxTokens: Int,
        temperature: Float,
        enableThinking: Boolean,
        stream: Boolean = false,
    ): String = buildJsonObject {
        put("model", settings.model.trim())
        put(
            "messages",
            buildJsonArray {
                messages.forEach { message ->
                    add(
                        buildJsonObject {
                            put("role", message.role)
                            put("content", message.content)
                        },
                    )
                }
            },
        )
        put("temperature", AiSettings.sanitizeTemperature(temperature))
        put("max_tokens", AiSettings.sanitizeMaxTokens(maxTokens))
        if (stream) put("stream", true)
        if (settings.isDashScopeCompatible) {
            put("enable_thinking", enableThinking)
            if (enableThinking && settings.isQwen4) {
                put("thinking_budget", THINKING_BUDGET)
            }
        }
    }.toString()

    private fun buildImageRequestBody(settings: AiSettings, images: List<ByteArray>, prompt: String): String {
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
            // 百炼混合思考模型：HTTP 直调时 enable_thinking 放请求体顶层。
            // 其它 OpenAI 兼容服务不额外加非标准参数，避免 400。
            if (settings.isDashScopeCompatible) {
                put("enable_thinking", settings.enableThinking)
                // Qwen4 起 max_tokens 限制「思维链 + 回答」总量，默认 thinking_budget=131072
                // 会远超我们的 max_tokens，导致 JSON 还没输出就被截断。字段抽取属轻量任务，
                // 显式给思维链一个较小预算（reasoning_effort 与 thinking_budget 不能同时传）。
                if (settings.enableThinking && settings.isQwen4) {
                    put("thinking_budget", THINKING_BUDGET)
                }
            }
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
        /** 思考链预算：够 6 张药盒图做跨面综合，又不至于吃掉回答的 token 额度。 */
        const val THINKING_BUDGET = 8192
        /** 问答回答限制在 2~4 句口语短句，512 tokens 足够且响应快。 */
        const val QA_MAX_TOKENS = 512
        const val QA_TEMPERATURE = 0.2f
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/** 一条 OpenAI 兼容 chat 消息（role: system/user/assistant）。 */
data class ChatMessage(val role: String, val content: String)
