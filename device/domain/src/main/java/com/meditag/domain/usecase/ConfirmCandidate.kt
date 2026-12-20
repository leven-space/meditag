package com.meditag.domain.usecase

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import java.util.UUID

/**
 * 把 AI 候选字段经人工确认后转为可落库的药品（纯 JVM，可单测）。
 * 铁律：药名必须由用户确认（不可为空）；来源按候选是否含 AI 字段标记，
 * 不能一律写成 manual，否则后台无法区分 AI 预填与纯手工录入。
 * 过期日期解析交给 CalculateExpiryStatus 统一口径，缺失则保留 null 由识别端标 UNKNOWN。
 */
class ConfirmCandidate {
    operator fun invoke(
        candidate: MedicineCandidate,
        confirmedName: String,
        confirmedProductionDate: String? = candidate.productionDate,
        confirmedExpiryDate: String? = candidate.expiryDate,
        familyId: String? = null,
        source: String = "",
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
            source = source.ifBlank { inferSource(candidate) },
            traceCode = candidate.traceCode?.trim()?.ifEmpty { null },
        )
    }

    companion object {
        /** 只要候选里出现任一 AI 识别字段（含置信度）就标 ai_candidate，否则视为纯手工录入。 */
        fun inferSource(candidate: MedicineCandidate): String {
            val hasAiField = !candidate.name.isNullOrBlank() ||
                !candidate.productionDate.isNullOrBlank() ||
                !candidate.expiryDate.isNullOrBlank() ||
                !candidate.traceCode.isNullOrBlank() ||
                candidate.nameConfidence > 0f ||
                candidate.productionDateConfidence > 0f ||
                candidate.expiryDateConfidence > 0f
            return if (hasAiField) "ai_candidate" else "manual"
        }
    }
}
