package com.meditag.domain.usecase

import com.meditag.domain.model.AiRecognizeMode
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.RecognitionReport
import com.meditag.domain.model.ResolvedTag
import com.meditag.domain.repository.MedicineRepository

/** 测试替身：只记录调用、返回预置结果，验证用例不依赖真实网络。 */
class FakeMedicineRepository(
    private val resolveResult: Result<ResolvedTag?> = Result.success(null),
    private val registerResult: Result<MedicineBatch>? = null,
    private val candidateResult: Result<MedicineCandidate> = Result.success(MedicineCandidate()),
    private val reportResult: Result<Unit> = Result.success(Unit),
) : MedicineRepository {

    var resolvedUid: String? = null
    var registeredMedicine: Medicine? = null
    var registeredPacks: List<MedicinePack> = emptyList()
    var registeredTags: List<NfcTag> = emptyList()

    var recognizedCode: String? = null
    var recognizedPhotoSize: Int? = null
    var recognizedMode: AiRecognizeMode? = null
    val reportedLogs: MutableList<RecognitionReport> = mutableListOf()

    override suspend fun resolveByUid(uid: String): ResolvedTag? {
        resolvedUid = uid
        return resolveResult.getOrThrow()
    }

    override suspend fun registerBatch(
        medicine: Medicine,
        packs: List<MedicinePack>,
        tags: List<NfcTag>,
    ): MedicineBatch {
        registeredMedicine = medicine
        registeredPacks = packs
        registeredTags = tags
        return registerResult?.getOrThrow() ?: MedicineBatch(medicine, packs, tags)
    }

    override suspend fun recognizeByCode(code: String, mode: AiRecognizeMode): MedicineCandidate {
        recognizedCode = code
        recognizedMode = mode
        return candidateResult.getOrThrow()
    }

    override suspend fun recognizeByPhoto(jpeg: ByteArray, mode: AiRecognizeMode): MedicineCandidate {
        recognizedPhotoSize = jpeg.size
        recognizedMode = mode
        return candidateResult.getOrThrow()
    }

    override suspend fun reportRecognition(report: RecognitionReport) {
        reportResult.getOrThrow()
        reportedLogs += report
    }
}
