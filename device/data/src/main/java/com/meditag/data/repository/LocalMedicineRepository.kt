package com.meditag.data.repository

import com.meditag.data.local.LocalMedicineStore
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.CancellationException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式药品仓储：入库与标签绑定全部落本机档案（不连后台）。
 * 异常统一包装为 [MedicineRepositoryException]，文案面向老人可读。
 */
@Singleton
class LocalMedicineRepository @Inject constructor(
    private val store: LocalMedicineStore,
) : MedicineRepository {

    override suspend fun resolveByTagUid(uid: String): Medicine? {
        val key = uid.trim()
        if (key.isEmpty()) return null
        return try {
            store.findByUid(key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw MedicineRepositoryException("本机档案读取失败，请重试", e)
        }
    }

    override suspend fun register(medicine: Medicine, photos: List<MedicinePhoto>): RegisteredMedicine {
        val packId = UUID.randomUUID().toString()
        val stored = try {
            store.add(medicine, packId, photos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw MedicineRepositoryException("本机保存失败，请检查存储空间后重试", e)
        }
        return RegisteredMedicine(medicine = stored, packId = packId)
    }

    override suspend fun bindTag(uid: String, packId: String) {
        val tagUid = uid.trim()
        if (tagUid.isEmpty()) throw MedicineRepositoryException("标签内容为空，请重新写入")
        try {
            val bound = store.bindTag(tagUid, packId)
            if (!bound) throw MedicineRepositoryException("找不到要绑定的药品记录，请重新录入")
        } catch (e: CancellationException) {
            throw e
        } catch (e: MedicineRepositoryException) {
            throw e
        } catch (e: Exception) {
            throw MedicineRepositoryException("本机保存失败，请重试", e)
        }
    }
}
