package com.meditag.data.config

import com.meditag.domain.config.ServerConfigRepository
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 把 Retrofit 的占位 host 替换为运行期配置的后台地址。
 * 这样换局域网 IP 只需在设备上改设置，不必改代码重装。
 */
class BaseUrlInterceptor @Inject constructor(
    private val serverConfig: ServerConfigRepository,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val base = serverConfig.baseUrl().toHttpUrlOrNull()
            ?: return chain.proceed(chain.request())
        val original = chain.request()
        val url = original.url.newBuilder()
            .scheme(base.scheme)
            .host(base.host)
            .port(base.port)
            .build()
        return chain.proceed(original.newBuilder().url(url).build())
    }
}
