package com.meditag.domain.config

import java.net.URI

/**
 * 设备端直连 AI 大模型的配置（纯 JVM，可单测）。
 *
 * 默认走通义千问（百炼）OpenAI 兼容接口；任何兼容 `/chat/completions` 的多模态服务都可填。
 * API Key 只保存在设备本机（加密存储），不写日志、不进仓库。
 */
data class AiSettings(
    val apiKey: String = "",
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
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

    /** 去掉首尾空白后的副本；保存前用 [normalizeBaseUrl] 校验地址。 */
    fun trimmed(): AiSettings = copy(
        apiKey = apiKey.trim(),
        baseUrl = normalizeBaseUrl(baseUrl) ?: baseUrl.trim().trimEnd('/'),
        model = model.trim(),
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
        const val DEFAULT_MODEL = "qwen-vl-max"
        private const val CHAT_SUFFIX = "/chat/completions"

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
