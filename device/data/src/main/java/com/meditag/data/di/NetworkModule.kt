package com.meditag.data.di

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
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Singleton

/** 网络与仓储依赖装配。绑定领域接口到云端实现，供 ViewModel 注入。 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    fun provideRetrofit(json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(ApiConfig.BASE_URL)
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
