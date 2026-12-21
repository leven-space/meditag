package com.meditag.data.ai

import android.util.Log
import com.meditag.domain.ai.AiModelsResponseParser
import com.meditag.domain.ai.OpenAiResponseParser
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.AiConnectionTest
import com.meditag.domain.model.AiModelInfo
import com.meditag.domain.repository.AiDiagnosticsException
import com.meditag.domain.repository.AiDiagnosticsRepository
import kotlinx.coroutines.CancellationException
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
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * DashScope 模型目录与连通性诊断（设备直连，遵循 DashScope SDK `models().list` 与 Chat Completions 协议）：
 * - 模型列表：优先原生 `GET {apiRoot}/api/v1/models`（带上下文长度/最大输出/输入模态/能力），
 *   非 DashScope 地址或原生返回 404/405 时回退 OpenAI 兼容 `GET {baseUrl}/models`；
 * - 连通性测试：以当前草稿配置发一条最小对话请求（max_tokens=8），统计耗时并返回可读结果；
 * - 日志只记录状态码，绝不打印密钥或响应正文。
 */
@Singleton
class DashScopeDiagnosticsRepository @Inject constructor(
    @Named("llm") private val client: OkHttpClient,
) : AiDiagnosticsRepository {

    override suspend fun listModels(settings: AiSettings): List<AiModelInfo> {
        requireKey(settings)
        val nativeEndpoint = settings.dashScopeModelsEndpoint()
        var nativeFailure: String? = null
        if (nativeEndpoint != null) {
            val collected = mutableListOf<AiModelInfo>()
            var nativeParsed = false
            var page = 1
            while (page <= MAX_MODEL_PAGES) {
                val response = request(
                    "GET",
                    "$nativeEndpoint?page_no=$page&page_size=$MODEL_PAGE_SIZE",
                    settings.apiKey,
                    null,
                )
                if (response.code in 200..299) {
                    val models = AiModelsResponseParser.parseDashScope(response.body)
                    if (models == null) {
                        nativeFailure = "模型列表返回格式无法识别"
                        break
                    }
                    nativeParsed = true
                    collected += models
                    // 本页不足一页说明已到末尾；满页则继续翻页（官方默认上限 100 条/页）
                    if (models.size < MODEL_PAGE_SIZE) break
                    page += 1
                } else if (response.code in FALLBACK_HTTP_CODES) {
                    if (collected.isEmpty()) nativeFailure = mapHttpError(response.code)
                    break
                } else {
                    throw AiDiagnosticsException(mapHttpError(response.code))
                }
            }
            if (nativeParsed) {
                if (collected.isEmpty()) throw AiDiagnosticsException("没有获取到可用模型，请检查密钥与接口地址")
                Log.i(TAG, "models fetched via dashscope native: ${collected.size}")
                return sorted(collected)
            }
        }
        val compatibleEndpoint = settings.openAiModelsEndpoint()
            ?: throw AiDiagnosticsException(nativeFailure ?: "AI 接口地址不正确，请到设置里检查")
        val fallback = request("GET", compatibleEndpoint, settings.apiKey, null)
        if (fallback.code !in 200..299) {
            throw AiDiagnosticsException(mapHttpError(fallback.code))
        }
        val models = AiModelsResponseParser.parseOpenAi(fallback.body)
            ?: throw AiDiagnosticsException(nativeFailure ?: "模型列表返回格式无法识别，请检查接口地址")
        if (models.isEmpty()) throw AiDiagnosticsException("没有获取到可用模型，请检查密钥与接口地址")
        Log.i(TAG, "models fetched via compatible endpoint: ${models.size}")
        return sorted(models)
    }

    override suspend fun testConnection(settings: AiSettings): AiConnectionTest {
        val model = settings.model.trim()
        if (!settings.isConfigured) return failure(model, "请先填写 AI 密钥（API Key）")
        val endpoint = settings.chatEndpoint() ?: return failure(model, "AI 接口地址不正确，请到设置里检查")
        if (model.isEmpty()) return failure(model, "请先填写模型名称，例如 qwen4-max")
        val body = buildJsonObject {
            put("model", model)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", TEST_PROMPT)
                        },
                    )
                },
            )
            // Qwen4 思考模式下 max_tokens 含思维链：探测请求也要跟着开关走，否则必然被截断
            val thinking = settings.enableThinking && settings.isDashScopeCompatible
            if (settings.isDashScopeCompatible) {
                put("enable_thinking", settings.enableThinking)
                if (thinking && settings.isQwen4) put("thinking_budget", TEST_THINKING_BUDGET)
            }
            put("max_tokens", if (thinking) TEST_MAX_TOKENS_WITH_THINKING else TEST_MAX_TOKENS)
            put("temperature", 0)
            put("stream", false)
        }.toString()
        val startedAt = System.nanoTime()
        return try {
            val response = request("POST", endpoint, settings.apiKey, body)
            val latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            if (response.code !in 200..299) {
                Log.w(TAG, "connection test failed: HTTP ${response.code}")
                AiConnectionTest(false, latencyMs, model, null, mapHttpError(response.code, response.body))
            } else {
                val content = OpenAiResponseParser.extractAssistantContent(response.body)
                if (content.isNullOrBlank()) {
                    AiConnectionTest(false, latencyMs, model, null, "AI 返回内容异常，请检查模型是否支持对话接口")
                } else {
                    Log.i(TAG, "connection test ok in ${latencyMs}ms")
                    AiConnectionTest(true, latencyMs, model, content.trim().take(REPLY_PREVIEW_LENGTH), "连接成功")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiDiagnosticsException) {
            val latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            AiConnectionTest(false, latencyMs, model, null, e.message ?: "连接失败，请重试")
        }
    }

    private fun requireKey(settings: AiSettings) {
        if (!settings.isConfigured) throw AiDiagnosticsException("请先填写 AI 密钥（API Key）")
        if (AiSettings.normalizeBaseUrl(settings.baseUrl) == null) {
            throw AiDiagnosticsException("AI 接口地址不正确，请到设置里检查")
        }
    }

    private fun failure(model: String, message: String) =
        AiConnectionTest(success = false, latencyMs = 0L, model = model, reply = null, message = message)

    private fun sorted(models: List<AiModelInfo>): List<AiModelInfo> =
        models.distinctBy { it.id }.sortedWith(
            compareByDescending<AiModelInfo> { it.supportsVision }.thenBy { it.id.lowercase() },
        )

    private suspend fun request(method: String, url: String, apiKey: String, jsonBody: String?): HttpResult {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
        if (method == "POST") {
            builder.post((jsonBody ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
        } else {
            builder.get()
        }
        val request = builder.build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(mapIoError(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val code = response.code
                    val body = response.use { resp ->
                        runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    }
                    if (continuation.isActive) continuation.resume(HttpResult(code, body))
                }
            })
        }
    }

    private fun mapIoError(e: IOException): AiDiagnosticsException = when (e) {
        is SocketTimeoutException, is InterruptedIOException ->
            AiDiagnosticsException("连接超时，请检查网络后重试", e)
        else -> AiDiagnosticsException("网络异常，请检查网络后重试", e)
    }

    private fun mapHttpError(code: Int, body: String? = null): String = when (code) {
        401, 403 -> "AI 密钥无效，请到设置里检查"
        404 -> "模型或接口地址不对，请检查模型名称与接口地址"
        400, 422 -> {
            val detail = body?.let(AiModelsResponseParser::errorMessage)?.take(ERROR_DETAIL_LENGTH)
            if (detail.isNullOrBlank()) "AI 请求被拒绝，请检查模型设置" else "请求被拒绝：$detail"
        }
        429 -> "请求过于频繁（429），请稍后重试"
        in 500..599 -> "AI 服务暂时不可用（$code），请稍后重试"
        else -> "请求失败（$code），请重试"
    }

    private data class HttpResult(val code: Int, val body: String)

    private companion object {
        const val TAG = "MeditagAi"
        const val TEST_PROMPT = "请回复 OK"
        const val TEST_MAX_TOKENS = 8
        /** 思考模式探测：思维链 + "OK" 共用的额度。 */
        const val TEST_MAX_TOKENS_WITH_THINKING = 8192
        const val TEST_THINKING_BUDGET = 2048
        const val REPLY_PREVIEW_LENGTH = 40
        const val ERROR_DETAIL_LENGTH = 60
        const val MODEL_PAGE_SIZE = 100
        const val MAX_MODEL_PAGES = 10
        val FALLBACK_HTTP_CODES = setOf(404, 405)
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
