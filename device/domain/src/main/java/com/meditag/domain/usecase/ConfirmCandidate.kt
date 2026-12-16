package com.meditag.domain.usecase

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import java.util.UUID

/**
 * 把 AI 候选字段经人工确认后转为可落库的药品（纯 JVM，可单测）。
 * 铁律：药名必须由用户确认（不可为空）；确认后 source=manual；
 * 过期日期解析交给 CalculateExpiryStatus 统一口径，缺失则保留 null 由识别端标 UNKNOWN。
 */
class ConfirmCandidate {
    operator fun invoke(
        candidate: MedicineCandidate,
        confirmedName: String,
        confirmedProductionDate: String? = candidate.productionDate,
        confirmedExpiryDate: String? = candidate.expiryDate,
        familyId: String? = null,
    ): Medicine {
        val name = confirmedName.trim()
        require(name.isNotEmpty()) { "药品名称不能为空，请重新录入" }
        return Medicine(
            id = UUID.randomUUID().toString(),
            name = name,
            productionDate = confirmedProductionDate?.trim()?.ifEmpty { null },
            expiryDate = confirmedExpiryDate?.trim()?.ifEmpty { null },
            nfcUid = candidate.nfcUid,
            familyId = familyId,
            source = "manual",
        )
    }
}
