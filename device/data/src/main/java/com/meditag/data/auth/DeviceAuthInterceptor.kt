package com.meditag.data.auth

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 设备令牌拦截器：给所有请求加 Authorization: Bearer <deviceToken>；
 * 收到 401 说明令牌已被家庭吊销/解绑，立即清除本地令牌，UI 会引导重新配对。
 */
class DeviceAuthInterceptor @Inject constructor(
    private val tokenStore: DeviceTokenStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenStore.token()
        val original = chain.request()
        val request = if (!token.isNullOrBlank() && original.header(HEADER) == null) {
            original.newBuilder().header(HEADER, "Bearer $token").build()
        } else {
            original
        }
        val response = chain.proceed(request)
        if (response.code == 401) {
            tokenStore.clear()
        }
        return response
    }

    private companion object {
        const val HEADER = "Authorization"
    }
}
