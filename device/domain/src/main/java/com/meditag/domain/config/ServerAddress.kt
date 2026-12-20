package com.meditag.domain.config

/** 后台地址的规范化与校验（纯 JVM，便于单测）。 */
object ServerAddress {

    // 只接受 http(s)://host[:port]，不允许路径/查询，避免请求被拼到意外位置
    private val PATTERN = Regex("^(https?)://(\\[[0-9a-fA-F:]+]|[A-Za-z0-9.-]+)(:\\d{1,5})?$")

    fun normalize(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (!PATTERN.matches(trimmed)) {
            return null
        }
        val port = PORT.find(trimmed)?.groupValues?.get(1)?.toIntOrNull()
        if (port != null && port !in 1..65535) {
            return null
        }
        return trimmed
    }

    private val PORT = Regex(":(\\d{1,5})$")
}
