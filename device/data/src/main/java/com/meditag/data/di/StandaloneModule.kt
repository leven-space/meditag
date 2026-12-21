package com.meditag.data.di

import android.content.Context
import com.meditag.data.ai.AiSettingsStore
import com.meditag.data.ai.DashScopeDiagnosticsRepository
import com.meditag.data.auth.StandaloneDeviceAuthRepository
import com.meditag.data.local.LocalMedicineStore
import com.meditag.data.repository.DirectAiRecognitionRepository
import com.meditag.data.repository.DirectDrugInfoRepository
import com.meditag.data.repository.DirectMedicineQaRepository
import com.meditag.data.repository.LocalMedicineRepository
import com.meditag.data.scan.BarcodeScanner
import com.meditag.data.scan.ZxingBarcodeScanner
import com.meditag.domain.repository.AiDiagnosticsRepository
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineQaRepository
import com.meditag.domain.repository.MedicineRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * 单机模式（当前默认）依赖装配：不连接后台，全部使用设备端实现。
 * - 药品档案：本地 JSON 文件（[LocalMedicineRepository]）
 * - AI 识别：设备直连 OpenAI 兼容多模态模型（[DirectAiRecognitionRepository]）
 * - AI 配置：本机加密存储（[AiSettingsStore]）
 * - 条码：端侧 ZXing 解码（[ZxingBarcodeScanner]）
 * - 设备身份：单机无需配对（[StandaloneDeviceAuthRepository]）
 *
 * 切回云端模式时，把这里的仓储绑定换回 `NetworkModule` 的云端实现即可。
 */
@Module
@InstallIn(SingletonComponent::class)
object StandaloneModule {

    /** 直连模型的长超时 client：图片 base64 上传 + 多模态推理可能超过普通请求上限。 */
    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val WRITE_TIMEOUT_SECONDS = 30L
    private const val READ_TIMEOUT_SECONDS = 60L
    private const val CALL_TIMEOUT_SECONDS = 90L

    @Provides
    @Singleton
    @Named("llm")
    fun provideLlmOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** 本地档案根目录固定为 filesDir/meditag；store 以纯 JVM File 构造，便于单测。 */
    @Provides
    @Singleton
    fun provideLocalMedicineStore(@ApplicationContext context: Context): LocalMedicineStore =
        LocalMedicineStore(File(context.filesDir, "meditag"))

    @Provides
    @Singleton
    fun provideMedicineRepository(impl: LocalMedicineRepository): MedicineRepository = impl

    @Provides
    @Singleton
    fun provideDeviceAuthRepository(impl: StandaloneDeviceAuthRepository): DeviceAuthRepository = impl

    @Provides
    @Singleton
    fun provideAiSettingsRepository(impl: AiSettingsStore): AiSettingsRepository = impl

    @Provides
    @Singleton
    fun provideBarcodeScanner(impl: ZxingBarcodeScanner): BarcodeScanner = impl

    @Provides
    @Singleton
    fun provideAiRecognitionRepository(impl: DirectAiRecognitionRepository): AiRecognitionRepository = impl

    @Provides
    @Singleton
    fun provideAiDiagnosticsRepository(impl: DashScopeDiagnosticsRepository): AiDiagnosticsRepository = impl

    /** 药品说明书要点：设备直连大模型实时整理（非官方说明书），与识别共用配置和网络通道。 */
    @Provides
    @Singleton
    fun provideDrugInfoRepository(impl: DirectDrugInfoRepository): DrugInfoRepository = impl

    /** 结果页药品知识问答：设备直连大模型纯文本多轮对话，与识别共用配置和网络通道。 */
    @Provides
    @Singleton
    fun provideMedicineQaRepository(impl: DirectMedicineQaRepository): MedicineQaRepository = impl
}
