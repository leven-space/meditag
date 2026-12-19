package com.meditag.data.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * 静态 API Token 拦截器（契约 §0「鉴权：Authorization: Bearer」）。
 * Token 只从构建配置注入（gradle property `meditag.apiToken` / 环境变量 `MEDITAG_API_TOKEN`），
 * 绝不硬编码、不入仓库、不写日志；为空时不加请求头，便于内网联调。
 */
class AuthInterceptor(private val token: String) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return chain.proceed(chain.request())
        return chain.proceed(
            chain.request().newBuilder()
                .header("Authorization", "Bearer $trimmed")
                .build(),
        )
    }
}
