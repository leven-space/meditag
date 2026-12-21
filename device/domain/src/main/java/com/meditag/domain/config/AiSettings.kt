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
    /** 最大输出 tokens：Qwen4 起该值限制「思维链 + 最终回答」总量，默认 32768，允许 1–262144。 */
    val maxTokens: Int = DEFAULT_MAX_TOKENS,
    /** 是否开启深度思考（qwen4-max 默认开启）；关闭时直接出结构化结果。 */
    val enableThinking: Boolean = DEFAULT_ENABLE_THINKING,
) {
    /** 是否已填写密钥；未配置时识别入口给出明确提示。 */
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    /** 是否 qwen4 系列（支持 `thinking_budget` / 1M 上下文 / 256K 思考模式输出）。 */
    val isQwen4: Boolean get() = model.trim().startsWith("qwen4", ignoreCase = true)

    /** 是否走百炼 OpenAI 兼容端点（决定要不要发 `enable_thinking` 这类非标准参数）。 */
    val isDashScopeCompatible: Boolean
        get() = normalizeBaseUrl(baseUrl)?.let { base ->
            base.endsWith(COMPATIBLE_SUFFIX) ||
                (base.endsWith(CHAT_SUFFIX) && base.removeSuffix(CHAT_SUFFIX).endsWith(COMPATIBLE_SUFFIX))
        } ?: false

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

    /**
     * 推导 DashScope WebSocket 服务 Host（默认 `dashscope.aliyuncs.com`，也兼容业务空间专属域名）：
     * 从已配置的 [baseUrl] 取 host，非法地址返回 null。
     */
    fun dashScopeHost(): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        return runCatching { URI(base).host?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    /** 去掉首尾空白并收敛参数范围的副本；保存前用 [normalizeBaseUrl] 校验地址。 */
    fun trimmed(): AiSettings = copy(
        apiKey = apiKey.trim(),
        baseUrl = normalizeBaseUrl(baseUrl) ?: baseUrl.trim().trimEnd('/'),
        model = model.trim(),
        temperature = sanitizeTemperature(temperature),
        maxTokens = sanitizeMaxTokens(maxTokens),
        enableThinking = enableThinking,
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
        /**
         * 默认模型 qwen4-max：新一代旗舰多模态（文本/图片/视频输入），1M 上下文，
         * 非思考模式最大输出 128K、思考模式 256K（思维链与回答共享预算），结构化输出原生支持。
         */
        const val DEFAULT_MODEL = "qwen4-max"
        /** 历史默认模型：2026-12 前用过；读取历史配置时自动迁移到 [DEFAULT_MODEL]。 */
        val LEGACY_DEFAULT_MODELS = setOf("qwen-vl-max", "qwen3-vl-plus", "qwen-vl-plus")
        const val LEGACY_DEFAULT_MODEL = "qwen-vl-max"
        const val DEFAULT_TEMPERATURE = 0f
        /** 默认最大输出：给思考链留足额度（Qwen4 起 max_tokens 含思维链），JSON 才不会被截断。 */
        const val DEFAULT_MAX_TOKENS = 32768
        /** 历史默认值（过小，Qwen4 思考模式下必然截断）：读取时自动迁移。 */
        val LEGACY_SMALL_MAX_TOKENS = setOf(1200, 2000)
        const val LEGACY_DEFAULT_MAX_TOKENS = 1200
        /** 深度思考默认开启（与 qwen4-max 官方默认一致）；关闭时走快速直接回答。 */
        const val DEFAULT_ENABLE_THINKING = true
        const val MIN_TEMPERATURE = 0f
        const val MAX_TEMPERATURE = 2f
        const val MIN_MAX_TOKENS = 1
        const val MAX_MAX_TOKENS = 262144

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
