package com.meditag.domain.config

import java.net.URI

/**
 * 设备端直连 AI 大模型的配置（纯 JVM，可单测）。
 *
 * 默认走通义千问（百炼）OpenAI 兼容接口；任何兼容 `/chat/completions` 的多模态服务都可填。
 * API Key 只保存在设备本机（加密存储），不写日志、不进仓库。
 * [temperature] 与 [maxTokens] 直接进入识别请求体；模型列表/连通性测试地址由 [baseUrl] 推导。
 */
data class AiSettings(
    val apiKey: String = "",
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    /** 采样温度：抽取任务默认 0（最稳定），允许 0.0–2.0。 */
    val temperature: Float = DEFAULT_TEMPERATURE,
    /** 最大输出 tokens：默认 1200，允许 1–32768。 */
    val maxTokens: Int = DEFAULT_MAX_TOKENS,
) {
    /** 是否已填写密钥；未配置时识别入口给出明确提示。 */
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    /**
     * 解析出实际的 chat/completions 地址：
     * - baseUrl 以 `/chat/completions` 结尾时直接使用（允许用户填完整地址）；
     * - 否则在 baseUrl 后补 `/chat/completions`（baseUrl 约定已含版本前缀，如 .../compatible-mode/v1）。
     * baseUrl 非法返回 null。
     */
    fun chatEndpoint(): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        return if (base.endsWith(CHAT_SUFFIX)) base else "$base$CHAT_SUFFIX"
    }

    /**
     * DashScope 原生模型列表接口（字段最全：上下文长度、输入输出模态、模型能力）：
     * `{apiRoot}/api/v1/models`。
     * - `.../compatible-mode/v1` → 去掉兼容前缀后缀后拼 `/api/v1/models`（官方百炼 / 业务空间 Host 均适用）；
     * - 非 DashScope 地址或无法推导时返回 null（调用方回退 [openAiModelsEndpoint]）。
     */
    fun dashScopeModelsEndpoint(): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        val root = when {
            base.endsWith(COMPATIBLE_SUFFIX) -> base.removeSuffix(COMPATIBLE_SUFFIX)
            base.endsWith(CHAT_SUFFIX) && base.removeSuffix(CHAT_SUFFIX).endsWith(COMPATIBLE_SUFFIX) ->
                base.removeSuffix(CHAT_SUFFIX).removeSuffix(COMPATIBLE_SUFFIX)
            else -> null
        } ?: return null
        return "$root$DASHSCOPE_MODELS_PATH"
    }

    /**
     * OpenAI 兼容模型列表接口（`{base}/models`），作为任意兼容服务的通用兜底。
     */
    fun openAiModelsEndpoint(): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        val root = if (base.endsWith(CHAT_SUFFIX)) base.removeSuffix(CHAT_SUFFIX) else base
        return "$root/models"
    }

    /** 去掉首尾空白并收敛参数范围的副本；保存前用 [normalizeBaseUrl] 校验地址。 */
    fun trimmed(): AiSettings = copy(
        apiKey = apiKey.trim(),
        baseUrl = normalizeBaseUrl(baseUrl) ?: baseUrl.trim().trimEnd('/'),
        model = model.trim(),
        temperature = sanitizeTemperature(temperature),
        maxTokens = sanitizeMaxTokens(maxTokens),
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
        /** 默认模型：2026-12 百炼模型目录中确认可用且支持图像输入的多模态模型（真机实测连通 430ms）。 */
        const val DEFAULT_MODEL = "qwen3-vl-plus"
        /** 早期默认模型（当前百炼目录已下线，会在渲染后返回 404）；读取历史配置时自动迁移到新默认。 */
        const val LEGACY_DEFAULT_MODEL = "qwen-vl-max"
        const val DEFAULT_TEMPERATURE = 0f
        const val DEFAULT_MAX_TOKENS = 1200
        const val MIN_TEMPERATURE = 0f
        const val MAX_TEMPERATURE = 2f
        const val MIN_MAX_TOKENS = 1
        const val MAX_MAX_TOKENS = 32768

        private const val CHAT_SUFFIX = "/chat/completions"
        private const val COMPATIBLE_SUFFIX = "/compatible-mode/v1"
        private const val DASHSCOPE_MODELS_PATH = "/api/v1/models"

        /** NaN/越界一律回落到默认值（安全兜底，不把非法数值发到上游）。 */
        fun sanitizeTemperature(value: Float): Float =
            if (value.isFinite() && value in MIN_TEMPERATURE..MAX_TEMPERATURE) value else DEFAULT_TEMPERATURE

        fun sanitizeMaxTokens(value: Int): Int =
            if (value in MIN_MAX_TOKENS..MAX_MAX_TOKENS) value else DEFAULT_MAX_TOKENS

        /**
         * 规范化并校验接口地址：仅接受 http(s)://host[:port][/path]，禁止空白、查询串与片段。
         * 合法返回去掉尾斜杠的地址；非法返回 null。
         */
        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null
            if (uri.rawQuery != null || uri.rawFragment != null) return null
            if (uri.userInfo != null) return null
            return trimmed
        }
    }
}
