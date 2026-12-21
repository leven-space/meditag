package com.meditag.data.repository

import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.PackDto
import com.meditag.data.remote.RecognitionReportDto
import com.meditag.data.remote.RegisterMedicineRequestDto
import com.meditag.data.remote.ResolveDto
import com.meditag.data.remote.TagBindDto
import com.meditag.data.remote.toDomain
import com.meditag.data.remote.toDto
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/**
 * 云端药品仓储实现（v3.5 三层模型）。云端优先：所有调用实时请求后台，不缓存全量、不排队补报。
 * 网络失败统一包装为领域异常，由 ViewModel 提示「网络异常，请重试」。
 */
class MedicineRepositoryImpl @Inject constructor(
    private val api: MeditagApi,
) : MedicineRepository {

    /** uid → pack → medicine；标签未绑定（404）返回 null。识别成功后异步补一条日志。 */
    override suspend fun resolveByTagUid(uid: String): Medicine? = try {
        val response = api.resolve(uid)
        reportRecognition(uid, response)
        response.medicine.toDomain()
    } catch (e: HttpException) {
        when (e.code()) {
            404 -> null
            401 -> throw DeviceNotBoundException()
            else -> throw MedicineRepositoryException("服务异常(${e.code()})，请稍后重试", e)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e)
    } catch (e: Exception) {
        throw MedicineRepositoryException("服务异常，请稍后重试", e)
    }

    /** 识别日志尽力上报：失败只丢日志，不能影响老人看到识别结果。 */
    private suspend fun reportRecognition(uid: String, response: ResolveDto) {
        try {
            api.reportRecognition(
                RecognitionReportDto(
                    id = UUID.randomUUID().toString(),
                    medicineId = response.medicine.id,
                    packId = response.pack?.id,
                    nfcUid = uid,
                    resultStatus = response.resultStatus ?: "unknown",
                    timestampEpoch = System.currentTimeMillis() / 1000,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 日志可丢，识别结果不可丢
        }
    }

    /**
     * 建档：1 批次 + 1 板（packIndex=1），返回服务端确认的板 id 供绑定标签。
     * 识别照片的服务端对象存储上传按 `docs/设备端_存储方案设计.md` 第 8 节后续接入，本期先保留签名。
     */
    @Suppress("UNUSED_PARAMETER")
    override suspend fun register(medicine: Medicine, photos: List<MedicinePhoto>): RegisteredMedicine {
        val packId = UUID.randomUUID().toString()
        return try {
            val detail = api.register(
                RegisterMedicineRequestDto(
                    medicine = medicine.toDto(),
                    packs = listOf(PackDto(id = packId, packIndex = 1)),
                ),
            )
            RegisteredMedicine(
                medicine = detail.medicine.toDomain(),
                packId = detail.packs.firstOrNull()?.id ?: packId,
            )
        } catch (e: HttpException) {
            if (e.code() == 401) throw DeviceNotBoundException()
            throw MedicineRepositoryException("服务异常(${e.code()})，请稍后重试", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw MedicineRepositoryException("网络异常，请重试", e)
        } catch (e: Exception) {
            throw MedicineRepositoryException("服务异常，请稍后重试", e)
        }
    }

    override suspend fun bindTag(uid: String, packId: String) {
        try {
            api.bindTag(TagBindDto(uid = uid, packId = packId))
        } catch (e: HttpException) {
            if (e.code() == 401) throw DeviceNotBoundException()
            throw MedicineRepositoryException("服务异常(${e.code()})，请稍后重试", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw MedicineRepositoryException("网络异常，请重试", e)
        } catch (e: Exception) {
            throw MedicineRepositoryException("服务异常，请稍后重试", e)
        }
    }
}
