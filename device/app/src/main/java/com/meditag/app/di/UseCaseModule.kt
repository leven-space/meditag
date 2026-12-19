package com.meditag.app.di

import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.CalculateExpiryStatus
import com.meditag.domain.usecase.ConfirmCandidate
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicineBatch
import com.meditag.domain.usecase.ReportRecognition
import com.meditag.domain.usecase.ResolveByUid
import com.meditag.domain.usecase.WritePackTags
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.scopes.ViewModelScoped

/**
 * 领域 UseCase 装配放在 app 层：domain 保持纯 Kotlin 不依赖 Hilt 注解。
 * 每个 ViewModel 获取独立 UseCase 实例（无状态，轻量）。
 */
@Module
@InstallIn(ViewModelComponent::class)
object UseCaseModule {

    @Provides
    @ViewModelScoped
    fun provideCalculateExpiryStatus(): CalculateExpiryStatus = CalculateExpiryStatus()

    @Provides
    @ViewModelScoped
    fun provideResolveByUid(
        repository: MedicineRepository,
        calculateExpiry: CalculateExpiryStatus,
    ): ResolveByUid = ResolveByUid(repository, calculateExpiry)

    @Provides
    @ViewModelScoped
    fun provideConfirmCandidate(): ConfirmCandidate = ConfirmCandidate()

    @Provides
    @ViewModelScoped
    fun provideWritePackTags(): WritePackTags = WritePackTags()

    @Provides
    @ViewModelScoped
    fun provideRegisterMedicineBatch(
        repository: MedicineRepository,
        confirmCandidate: ConfirmCandidate,
    ): RegisterMedicineBatch = RegisterMedicineBatch(repository, confirmCandidate)

    @Provides
    @ViewModelScoped
    fun provideRecognizeMedicine(repository: MedicineRepository): RecognizeMedicine =
        RecognizeMedicine(repository)

    @Provides
    @ViewModelScoped
    fun provideReportRecognition(repository: MedicineRepository): ReportRecognition =
        ReportRecognition(repository)
}
