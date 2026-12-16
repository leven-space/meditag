package com.meditag.data.repository

import com.meditag.data.remote.ApiErrorDto
import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.toDomain
import com.meditag.data.remote.toRequest
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.ResolvedTag
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.serialization.json.Json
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
}
