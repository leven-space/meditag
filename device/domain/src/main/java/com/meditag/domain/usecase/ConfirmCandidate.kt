package com.meditag.domain.usecase

import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import java.util.UUID

/**
 * 把 AI/扫码候选字段经人工确认后转为可落库的药品批次（纯 JVM，可单测）。
 * 铁律：药名必须由用户确认（不可为空）；AI 只做候选，不产出身份断言；
 * 过期日期解析交给 CalculateExpiryStatus 统一口径，缺失则留 null 由识别端标 UNKNOWN。
 */
class ConfirmCandidate {
    operator fun invoke(
        candidate: MedicineCandidate,
        confirmedName: String,
        confirmedSpec: String? = candidate.spec,
        confirmedProducer: String? = candidate.producer,
        confirmedBatchNo: String? = null,
        confirmedProductionDate: String? = candidate.productionDate,
        confirmedExpiryDate: String? = candidate.expiryDate,
        confirmedTraceCode: String? = candidate.traceCode,
        familyId: String? = null,
        identitySource: IdentitySource = IdentitySource.MANUAL,
    ): Medicine {
        val name = confirmedName.trim()
        require(name.isNotEmpty()) { "药品名称不能为空，请重新录入" }
        return Medicine(
            id = UUID.randomUUID().toString(),
            name = name,
            spec = confirmedSpec.clean(),
            producer = confirmedProducer.clean(),
            productionDate = confirmedProductionDate.clean(),
            expiryDate = confirmedExpiryDate.clean(),
            batchNo = confirmedBatchNo.clean(),
            traceCode = confirmedTraceCode.clean(),
            familyId = familyId,
            source = Medicine.SOURCE_MANUAL,
            identitySource = identitySource,
            needsTag = false,
        )
    }

    private fun String?.clean(): String? = this?.trim()?.ifEmpty { null }
}
