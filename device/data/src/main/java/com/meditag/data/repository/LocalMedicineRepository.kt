package com.meditag.data.repository

import com.meditag.data.local.LocalMedicineStore
import com.meditag.domain.model.Drug
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式药品仓储：入库、药组/批次/药板维护与标签绑定全部落本机档案（不连后台）。
 * 异常统一包装为 [MedicineRepositoryException]，文案面向老人可读。
 */
@Singleton
class LocalMedicineRepository @Inject constructor(
    private val store: LocalMedicineStore,
) : MedicineRepository {

    override suspend fun loadLibrary(): MedicineLibrary =
        guarded("药箱读取失败，请重试") { store.loadLibrary() }

    override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack =
        guarded("本机保存失败，请检查存储空间后重试") { store.registerPack(input, photos) }

    override suspend fun updatePack(drug: Drug, pack: Pack): RegisteredPack =
        guarded("本机保存失败，请检查存储空间后重试") { store.updatePack(drug, pack) }

    override suspend fun deletePack(packId: String) {
        guarded("本机删除失败，请重试") {
            if (!store.deletePack(packId)) throw MedicineRepositoryException("找不到要删除的药盒记录")
        }
    }

    override suspend fun setBoardCount(packId: String, count: Int): Pack {
        if (count !in 1..Pack.MAX_BOARDS) {
            throw MedicineRepositoryException("药板数量应在 1 到 ${Pack.MAX_BOARDS} 之间")
        }
        val library = guarded("本机保存失败，请检查存储空间后重试") { store.loadLibrary() }
        val pack = library.packs.firstOrNull { it.id == packId }
            ?: throw MedicineRepositoryException("找不到要设置药板的药盒")
        val removedBound = pack.boards
            .filter { it.index > count && it.bound }
            .minOfOrNull { it.index }
        if (removedBound != null) {
            throw MedicineRepositoryException("第 $removedBound 板已贴标签，药板数量不能少于 $removedBound")
        }
        return guarded("本机保存失败，请检查存储空间后重试") {
            store.setBoardCount(packId, count)
                ?: throw MedicineRepositoryException("找不到要设置药板的药盒")
        }
    }

    override suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
        val tagUid = uid.trim()
        if (tagUid.isEmpty()) throw MedicineRepositoryException("标签内容为空，请重新写入")
        return guarded("本机保存失败，请重试") {
            store.bindBoardTag(packId, boardId, tagUid)
                ?: throw MedicineRepositoryException("找不到要绑定标签的药板，请重新录入")
        }
    }

    override suspend fun resolveByTagUid(uid: String): TaggedMedicine? {
        val key = uid.trim()
        if (key.isEmpty()) return null
        return guarded("本机档案读取失败，请重试") { store.resolveByTagUid(key) }
    }

    override suspend fun resolvePhotoPath(relativePath: String): String? = runCatching {
        store.resolvePhotoFile(relativePath)?.takeIf { it.exists() }?.absolutePath
    }.getOrNull()

    override suspend fun deletePackPhoto(packId: String, relativePath: String) {
        guarded("照片删除失败，请重试") {
            store.deletePackPhoto(packId, relativePath)
                ?: throw MedicineRepositoryException("找不到要删除照片的药盒")
        }
    }

    override suspend fun setPackPhotoCover(packId: String, relativePath: String): Pack =
        guarded("封面设置失败，请重试") {
            store.setPackPhotoCover(packId, relativePath)
                ?: throw MedicineRepositoryException("找不到要设置封面的药盒")
        }

    /** 统一异常包装：保留取消异常与已包装的领域异常，其余（含索引损坏）转成面向老人的可读提示。 */
    private suspend fun <T> guarded(message: String, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: MedicineRepositoryException) {
        throw e
    } catch (e: Exception) {
        throw MedicineRepositoryException(message, e)
    }
}
