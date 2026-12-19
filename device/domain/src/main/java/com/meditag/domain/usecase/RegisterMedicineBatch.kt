package com.meditag.domain.usecase

import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.MedicineBatch
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.TagUid
import com.meditag.domain.model.TagWriteStatus
import com.meditag.domain.repository.MedicineRepository
import java.util.UUID

/**
 * 多板建档用例（纯 JVM，可单测）：人工确认候选 → 生成 1 批次 + N 板 + N 标签 → 一次事务上报。
 * 契约 §3.1：任一步失败由服务端整体回滚，客户端只做一次请求，不逐板拆请求、不建本地待报队列。
 * 没有可写标签时（视觉冷启动）packs 可为空、needsTag = true，由网页提示「待补标签」。
 */
class RegisterMedicineBatch(
    private val repository: MedicineRepository,
    private val confirmCandidate: ConfirmCandidate = ConfirmCandidate(),
) {
    suspend operator fun invoke(
        candidate: MedicineCandidate = MedicineCandidate(),
        confirmedName: String,
        confirmedSpec: String? = null,
        confirmedProducer: String? = null,
        confirmedBatchNo: String? = null,
        confirmedProductionDate: String? = null,
        confirmedExpiryDate: String? = null,
        confirmedTraceCode: String? = null,
        familyId: String? = null,
        identitySource: IdentitySource = IdentitySource.MANUAL,
        /** 逐板标签 UID，下标即板序号-1；null/空白 表示该板暂未贴标签。 */
        tagUids: List<String?> = emptyList(),
    ): MedicineBatch {
        val draft = confirmCandidate(
            candidate = candidate,
            confirmedName = confirmedName,
            confirmedSpec = confirmedSpec,
            confirmedProducer = confirmedProducer,
            confirmedBatchNo = confirmedBatchNo,
            confirmedProductionDate = confirmedProductionDate,
            confirmedExpiryDate = confirmedExpiryDate,
            confirmedTraceCode = confirmedTraceCode,
            familyId = familyId,
            identitySource = identitySource,
        )

        val packs = tagUids.indices.map { index ->
            MedicinePack(
                id = UUID.randomUUID().toString(),
                medicineId = draft.id,
                packIndex = index + 1,
            )
        }
        val tags = tagUids.mapIndexedNotNull { index, rawUid ->
            val uid = TagUid.normalize(rawUid) ?: return@mapIndexedNotNull null
            require(TagUid.isValid(uid)) { "第 ${index + 1} 板的标签编号异常，请重写标签" }
            NfcTag(uid = uid, packId = packs[index].id, writeStatus = TagWriteStatus.OK)
        }
        require(tags.size == tags.map { it.uid }.distinct().size) { "两块板不能贴同一张标签，请检查后重试" }

        // 有板没标签（或视觉冷启动一块板都还没建）都算「待补标签」，网页据此提示
        val medicine = draft.copy(needsTag = packs.isEmpty() || tags.size < packs.size)
        return repository.registerBatch(medicine = medicine, packs = packs, tags = tags)
    }
}
