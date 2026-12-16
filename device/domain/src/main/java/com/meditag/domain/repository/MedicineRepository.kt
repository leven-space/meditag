package com.meditag.domain.repository

import com.meditag.domain.model.Medicine

/**
 * 药品仓储接口（纯领域，不依赖 Android/网络框架）。
 * 云端优先：实现方必须实时请求云端，失败抛 [MedicineRepositoryException] 由上层提示重试。
 */
interface MedicineRepository {
    /** 按 ID 查云端详情；未找到返回 null，网络/服务端失败抛异常。 */
    suspend fun getById(id: String): Medicine?

    /** 上报/新建药品（幂等，以 id 为键）。 */
    suspend fun upsert(medicine: Medicine): Medicine
}

/** 云端访问失败（网络异常/服务端错误），上层据此显示「网络异常，请重试」。 */
class MedicineRepositoryException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
