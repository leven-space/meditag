package com.meditag.data.repository

import com.meditag.data.remote.MeditagApi
import com.meditag.data.remote.toDomain
import com.meditag.data.remote.toDto
import com.meditag.domain.model.Medicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

/**
 * 云端药品仓储实现。云端优先：所有调用实时请求后台，不缓存全量、不排队补报。
 * 网络失败统一包装为领域异常，由 ViewModel 提示「网络异常，请重试」。
 */
class MedicineRepositoryImpl @Inject constructor(
    private val api: MeditagApi,
) : MedicineRepository {

    override suspend fun getById(id: String): Medicine? = try {
        api.getMedicine(id).toDomain()
    } catch (e: HttpException) {
        if (e.code() == 404) null
        else throw MedicineRepositoryException("服务异常(${e.code()})，请稍后重试", e)
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e)
    }

    override suspend fun upsert(medicine: Medicine): Medicine = try {
        api.upsertMedicine(medicine.toDto()).toDomain()
    } catch (e: IOException) {
        throw MedicineRepositoryException("网络异常，请重试", e)
    } catch (e: Exception) {
        throw MedicineRepositoryException("服务异常，请稍后重试", e)
    }
}
