package com.meditag.data.di

import com.meditag.data.auth.DeviceAuthInterceptor
import com.meditag.data.auth.DeviceAuthRepositoryImpl
import com.meditag.data.config.BaseUrlInterceptor
import com.meditag.data.config.ServerConfigStore
import com.meditag.data.remote.ApiConfig
import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.SpeechApi
import com.meditag.data.repository.AiRecognitionRepositoryImpl
import com.meditag.data.repository.MedicineRepositoryImpl
import com.meditag.data.repository.SpeechRepositoryImpl
import com.meditag.domain.config.ServerConfigRepository
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.SpeechRepository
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
import javax.inject.Named
import javax.inject.Singleton

/** 网络与仓储依赖装配。绑定领域接口到云端实现，供 ViewModel 注入。 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** 普通查询/上报：短超时，失败即提示重试（不做补报队列）。 */
    private const val CONNECT_TIMEOUT_SECONDS = 10L
    private const val READ_TIMEOUT_SECONDS = 20L
    private const val WRITE_TIMEOUT_SECONDS = 20L
    private const val CALL_TIMEOUT_SECONDS = 30L

    /** AI/语音等长耗时调用：单独放宽读与整体超时。 */
    private const val AI_READ_TIMEOUT_SECONDS = 60L
    private const val AI_WRITE_TIMEOUT_SECONDS = 30L
    private const val AI_CALL_TIMEOUT_SECONDS = 75L

    @Provides
    @Singleton
    fun provideJson(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        baseUrlInterceptor: BaseUrlInterceptor,
        authInterceptor: DeviceAuthInterceptor,
    ): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .addInterceptor(baseUrlInterceptor)
        .addInterceptor(authInterceptor)
        .build()

    /** 长耗时 client：复用拦截器，仅放宽超时，供语音与后续 AI 识别使用。 */
    @Provides
    @Singleton
    @Named("ai")
    fun provideAiOkHttpClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .readTimeout(AI_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(AI_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(AI_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(json: Json, client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(ApiConfig.RETROFIT_PLACEHOLDER)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    @Named("ai")
    fun provideAiRetrofit(json: Json, @Named("ai") client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(ApiConfig.RETROFIT_PLACEHOLDER)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideMeditagApi(retrofit: Retrofit): MeditagApi =
        retrofit.create(MeditagApi::class.java)

    /** AI 识别用长超时实例：图片上传/云端推理可能超过普通 30s 上限。 */
    @Provides
    @Singleton
    @Named("ai")
    fun provideAiMeditagApi(@Named("ai") retrofit: Retrofit): MeditagApi =
        retrofit.create(MeditagApi::class.java)

    @Provides
    @Singleton
    fun provideSpeechApi(@Named("ai") retrofit: Retrofit): SpeechApi =
        retrofit.create(SpeechApi::class.java)

    @Provides
    @Singleton
    fun provideMedicineRepository(impl: MedicineRepositoryImpl): MedicineRepository = impl

    @Provides
    @Singleton
    fun provideDeviceAuthRepository(impl: DeviceAuthRepositoryImpl): DeviceAuthRepository = impl

    @Provides
    @Singleton
    fun provideSpeechRepository(impl: SpeechRepositoryImpl): SpeechRepository = impl

    @Provides
    @Singleton
    fun provideServerConfigRepository(impl: ServerConfigStore): ServerConfigRepository = impl

    @Provides
    @Singleton
    fun provideAiRecognitionRepository(impl: AiRecognitionRepositoryImpl): AiRecognitionRepository = impl
}
