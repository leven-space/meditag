package com.meditag.data.repository

import com.meditag.data.remote.ApiErrorDto
import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.toCandidate
import com.meditag.data.remote.toDomain
import com.meditag.data.remote.toDto
import com.meditag.data.remote.toRequest
import com.meditag.domain.model.AiRecognizeMode
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.RecognitionReport
import com.meditag.domain.model.ResolvedTag
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

/**
 * 云端药品仓储实现（契约 v2 三层模型）。云端优先：所有调用实时请求后台，不缓存全量、不排队补报。
 * 404 表示「标签未建档」→ 返回 null 让页面自动转建档；其余失败统一包装为领域异常供大字提示。
 */
class MedicineRepositoryImpl @Inject constructor(
    private val api: MeditagApi,
    private val json: Json,
) : MedicineRepository {

    override suspend fun resolveByUid(uid: String): ResolvedTag? {
        val normalized = TagUid.normalize(uid)
            ?: throw MedicineRepositoryException("没读到标签信息，请重新贴一下", null, FailureKind.NOT_FOUND)
        return try {
            api.resolve(normalized).toDomain()
        } catch (e: HttpException) {
            when (e.code()) {
                404 -> null
                400 -> throw MedicineRepositoryException("标签信息异常，请重贴后重试", e, FailureKind.NOT_FOUND)
                else -> throw MedicineRepositoryException(
                    parseError(e)?.message ?: "服务异常(${e.code()})，请稍后重试",
                    e,
                    FailureKind.SERVICE,
                )
            }
        } catch (e: IOException) {
            throw MedicineRepositoryException("网络异常，请重试", e, FailureKind.NETWORK)
        }
    }

    override suspend fun registerBatch(
        medicine: Medicine,
        packs: List<MedicinePack>,
        tags: List<NfcTag>,
    ): MedicineBatch = try {
        api.registerBatch(medicine.toRequest(packs, tags)).toDomain()
    } catch (e: HttpException) {
        val error = parseError(e)
        val kind = when (error?.code) {
            "DUPLICATE_BATCH_NO", "DUPLICATE_TRACE_CODE" -> FailureKind.DUPLICATE_BATCH
            "UID_ALREADY_BOUND", "PACK_INDEX_CONFLICT" -> FailureKind.UID_ALREADY_BOUND
            "VALIDATION_FAILED" -> FailureKind.SERVICE
            else -> FailureKind.SERVICE
        }
        throw MedicineRepositoryException(
            error?.message ?: "服务异常(${e.code()})，请稍后重试",
            e,
            kind,
        )
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e, FailureKind.NETWORK)
    }

    /** 解析后台结构化错误体（契约 §4）；解析失败不掩盖原始 HTTP 状态。 */
    private fun parseError(e: HttpException): ApiErrorDto? = try {
        e.response()?.errorBody()?.string()?.takeIf { it.isNotBlank() }?.let {
            json.decodeFromString(ApiErrorDto.serializer(), it)
        }
    } catch (_: Exception) {
        null
    }

    /** 扫码码数据 → 云端 AI 候选（契约 §3.11 `mode=label`）。 */
    override suspend fun recognizeByCode(code: String, mode: AiRecognizeMode): MedicineCandidate = try {
        val body = code.toRequestBody(CODE_MEDIA_TYPE)
        api.recognizeByCode(mode.wire, body).toCandidate()
    } catch (e: HttpException) {
        throw aiFailure(e)
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e, FailureKind.NETWORK)
    }

    /** 拍照 → 云端视觉候选（契约 §3.11 `mode=vision`，本版服务端 501）。 */
    override suspend fun recognizeByPhoto(jpeg: ByteArray, mode: AiRecognizeMode): MedicineCandidate = try {
        val part = MultipartBody.Part.createFormData(
            "image",
            "capture.jpg",
            jpeg.toRequestBody(IMAGE_MEDIA_TYPE),
        )
        api.recognizeByPhoto(mode.wire, part).toCandidate()
    } catch (e: HttpException) {
        throw aiFailure(e)
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e, FailureKind.NETWORK)
    }

    /** 识别记录上报（契约 §3.8）：失败直接抛给页面提示重试，不落本地队列。 */
    override suspend fun reportRecognition(report: RecognitionReport) {
        try {
            api.reportRecognition(report.toDto())
        } catch (e: HttpException) {
            throw MedicineRepositoryException(
                parseError(e)?.message ?: "识别记录没上传成功",
                e,
                FailureKind.SERVICE,
            )
        } catch (e: IOException) {
            throw MedicineRepositoryException("网络异常，识别记录没上传成功", e, FailureKind.NETWORK)
        }
    }

    /** AI 通道失败分类：501 模式未开放、503 Key 未配置都降级为「改用扫码/手动」。 */
    private fun aiFailure(e: HttpException): MedicineRepositoryException {
        val message = parseError(e)?.message
        return when (e.code()) {
            501 -> MedicineRepositoryException(
                message ?: "视觉识别暂未开放，请用扫码或手动录入",
                e,
                FailureKind.NOT_IMPLEMENTED,
            )
            503 -> MedicineRepositoryException(
                message ?: "云端 AI 暂时不可用，请用扫码或手动录入",
                e,
                FailureKind.AI_UNAVAILABLE,
            )
            else -> MedicineRepositoryException(
                message ?: "服务异常(${e.code()})，请稍后重试",
                e,
                FailureKind.SERVICE,
            )
        }
    }

    private companion object {
        val CODE_MEDIA_TYPE = "text/plain".toMediaType()
        val IMAGE_MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
