package com.meditag.domain.repository

import com.meditag.domain.model.Drug
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine

/**
 * 药品仓储接口（纯领域，不依赖 Android/网络框架）。
 * 单机模式实现读写本机档案；失败抛 [MedicineRepositoryException] 由上层提示重试。
 */
interface MedicineRepository {
    /** 读取本机完整药品库（药组 + 批次 + 药板 + 照片元数据）；失败抛异常。 */
    suspend fun loadLibrary(): MedicineLibrary

    /**
     * 新增一盒（批次）：同药组（药名+规格+厂家）自动并入已有药组，否则新建药组。
     * [photos] 为本次确认入库关联的识别照片，按 pack.id 落盘并关联。
     */
    suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto> = emptyList()): RegisteredPack

    /** 修改药组字段（药名/规格/厂家，影响同药所有盒）与批次字段；保留照片、药板与创建时间。 */
    suspend fun updatePack(drug: Drug, pack: Pack): RegisteredPack {
        throw MedicineRepositoryException("本机暂不支持修改药品")
    }

    /** 删除一盒及其照片目录与药板标签绑定；药组无剩余盒时一并删除。 */
    suspend fun deletePack(packId: String) {
        throw MedicineRepositoryException("本机暂不支持删除药品")
    }

    /** 设置某盒的药板数量（生成/裁剪槽位）；已贴标签的药板不可被裁掉。 */
    suspend fun setBoardCount(packId: String, count: Int): Pack {
        throw MedicineRepositoryException("本机暂不支持设置药板数量")
    }

    /** 把标签 UID 绑定到指定药板；同一 UID 全局只保留最后一次绑定，重写替换旧 UID。 */
    suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
        throw MedicineRepositoryException("本机暂不支持绑定标签")
    }

    /** 按标签 UID 定位 药板 → 批次 → 药组；未绑定返回 null。 */
    suspend fun resolveByTagUid(uid: String): TaggedMedicine?

    /** 把档案里的照片相对路径解析为本机绝对路径；越界或文件缺失返回 null。 */
    suspend fun resolvePhotoPath(relativePath: String): String? = null

    /** 删除某盒中的一张入库照片：同时删除本机文件与档案引用；路径不属于该盒时抛异常。 */
    suspend fun deletePackPhoto(packId: String, relativePath: String) {
        throw MedicineRepositoryException("本机暂不支持删除照片")
    }

    /** 把指定照片移到该盒照片列表首位（作为封面）；未知路径抛异常。 */
    suspend fun setPackPhotoCover(packId: String, relativePath: String): Pack {
        throw MedicineRepositoryException("本机暂不支持设置封面")
    }
}

/** 本地访问失败（存储异常/校验失败），上层据此显示可读提示。 */
open class MedicineRepositoryException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
