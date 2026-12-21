package com.meditag.app.di

import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.repository.MedicineQaRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.CalculateExpiryStatus
import com.meditag.domain.usecase.ConfirmCandidate
import com.meditag.domain.usecase.DeletePack
import com.meditag.domain.usecase.LookupDrugByCode
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.QueryMedicineInventory
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import com.meditag.domain.usecase.UpdateMedicine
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
    fun provideConfirmCandidate(): ConfirmCandidate = ConfirmCandidate()

    @Provides
    @ViewModelScoped
    fun provideRegisterMedicine(
        repository: MedicineRepository,
        confirmCandidate: ConfirmCandidate,
    ): RegisterMedicine = RegisterMedicine(repository, confirmCandidate)

    @Provides
    @ViewModelScoped
    fun provideBindTag(repository: MedicineRepository): BindTag = BindTag(repository)

    @Provides
    @ViewModelScoped
    fun provideBuildMedicineAnnouncement(): BuildMedicineAnnouncement = BuildMedicineAnnouncement()

    @Provides
    @ViewModelScoped
    fun provideRecognizeMedicine(repository: AiRecognitionRepository): RecognizeMedicine =
        RecognizeMedicine(repository)

    @Provides
    @ViewModelScoped
    fun provideLookupDrugInstruction(repository: DrugInfoRepository): LookupDrugInstruction =
        LookupDrugInstruction(repository)

    @Provides
    @ViewModelScoped
    fun provideLookupDrugByCode(repository: DrugInfoRepository): LookupDrugByCode =
        LookupDrugByCode(repository)

    @Provides
    @ViewModelScoped
    fun provideAskMedicineQuestion(repository: MedicineQaRepository): AskMedicineQuestion =
        AskMedicineQuestion(repository)

    @Provides
    @ViewModelScoped
    fun provideReadTaggedMedicine(
        repository: MedicineRepository,
        calculateExpiry: CalculateExpiryStatus,
    ): ReadTaggedMedicine = ReadTaggedMedicine(repository, calculateExpiry)

    @Provides
    @ViewModelScoped
    fun provideQueryMedicineInventory(
        repository: MedicineRepository,
        calculateExpiry: CalculateExpiryStatus,
    ): QueryMedicineInventory = QueryMedicineInventory(repository, calculateExpiry)

    @Provides
    @ViewModelScoped
    fun provideUpdateMedicine(repository: MedicineRepository): UpdateMedicine = UpdateMedicine(repository)

    @Provides
    @ViewModelScoped
    fun provideDeletePack(repository: MedicineRepository): DeletePack = DeletePack(repository)
}
