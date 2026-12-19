package com.meditag.data.di

import com.meditag.data.network.AuthInterceptor
import com.meditag.data.remote.ApiConfig
import com.meditag.data.remote.MeditagApi
import com.meditag.data.repository.MedicineRepositoryImpl
import com.meditag.domain.repository.MedicineRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/** 网络与仓储依赖装配。绑定领域接口到云端实现，供 ViewModel 注入。 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json { ignoreUnknownKeys = true }

    /**
     * 带静态 Token 的 OkHttp 客户端（契约 §0）：Token 由构建配置注入，源码与日志都不出现明文。
     * 超时按老人家用网络（弱网）留足余量，失败仍走「大字提示重试」，不做重试队列。
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(ApiConfig.API_TOKEN))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(json: Json, client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(ApiConfig.BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideMeditagApi(retrofit: Retrofit): MeditagApi =
        retrofit.create(MeditagApi::class.java)

    @Provides
    @Singleton
    fun provideMedicineRepository(impl: MedicineRepositoryImpl): MedicineRepository = impl
}
