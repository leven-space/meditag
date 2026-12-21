package com.meditag.domain.repository

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine

/**
 * 药品仓储接口（纯领域，不依赖 Android/网络框架）。
 * 云端优先：实现方必须实时请求云端，失败抛 [MedicineRepositoryException] 由上层提示重试。
 */
interface MedicineRepository {
    /** 按标签 UID 查云端（v3.5：uid → pack → medicine）；未绑定返回 null，网络/服务端失败抛异常。 */
    suspend fun resolveByTagUid(uid: String): Medicine?

    /**
     * 建档：1 个药品批次 + 1 块实物板（幂等，以 medicine.id 为键），返回可绑标签的板 id。
     * [photos] 为本次确认入库关联的识别照片；设备端会落盘并与档案关联，云端实现按服务端方案后续上传。
     */
    suspend fun register(medicine: Medicine, photos: List<MedicinePhoto> = emptyList()): RegisteredMedicine

    /** 绑定标签 UID → 实物板；标签写坏重贴时以本次覆盖。 */
    suspend fun bindTag(uid: String, packId: String)

    /**
     * 查询全部药品档案（药箱库存）；状态分类与排序由领域用例统一处理。
     * 单机模式读取本地档案；读取失败抛 [MedicineRepositoryException]。
     */
    suspend fun listMedicines(): List<Medicine>
}

/** 云端访问失败（网络异常/服务端错误），上层据此显示「网络异常，请重试」。 */
class MedicineRepositoryException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
