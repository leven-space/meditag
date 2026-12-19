package com.meditag.domain.repository

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.ResolvedTag

/**
 * 药品仓储接口（纯领域，不依赖 Android/网络框架）。
 * 云端优先：实现方必须实时请求云端，失败抛 [MedicineRepositoryException] 由上层提示重试。
 */
interface MedicineRepository {
    /**
     * 碰一碰核心：UID → 板 → 批次，一次请求拿全（契约 §3.4）。
     * 标签未建档返回 null（页面据此自动转「建档」分流）；网络/服务端失败抛异常。
     */
    suspend fun resolveByUid(uid: String): ResolvedTag?

    /** 1 批次 + N 板 + N 标签一次事务上报（契约 §3.1），失败由服务端整体回滚。 */
    suspend fun registerBatch(
        medicine: Medicine,
        packs: List<MedicinePack>,
        tags: List<NfcTag>,
    ): MedicineBatch
}

/** 失败分类：决定页面提示文案与「重试 / 转建档 / 追加板」的动作。 */
enum class FailureKind {
    /** 标签/药品未建档（404），可自动转入建档流程。 */
    NOT_FOUND,

    /** 网络不可达，提示「网络异常，请重试」。 */
    NETWORK,

    /** 服务端异常（5xx 等），提示稍后重试。 */
    SERVICE,

    /** 同批号/追溯码重复建档（409）。 */
    DUPLICATE_BATCH,

    /** 标签已被其他药品占用（409），需人工核对。 */
    UID_ALREADY_BOUND,
}

/** 云端访问失败（网络异常/服务端错误），上层据此显示「网络异常，请重试」。 */
class MedicineRepositoryException(
    message: String,
    cause: Throwable? = null,
    val kind: FailureKind = FailureKind.SERVICE,
) : RuntimeException(message, cause)
