package com.meditag.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * DashScope 实时语音（ASR/TTS）WebSocket 专用 OkHttpClient：
 * 长连接读超时置 0，靠 ping 保活；普通请求 client 的 60s 读超时会掐断静默中的会话。
 */
@Module
@InstallIn(SingletonComponent::class)
object RealtimeModule {

    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val WRITE_TIMEOUT_SECONDS = 30L
    private const val PING_INTERVAL_SECONDS = 20L

    @Provides
    @Singleton
    @Named("realtime")
    fun provideRealtimeOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
        .build()
}
