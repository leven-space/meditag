package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.PackInput

/**
 * 把 AI 候选字段经人工确认后转为可落库的一盒药品输入（纯 JVM，可单测）。
 * 铁律：药名必须由用户确认（不可为空）；来源按候选是否含 AI 字段标记，
 * 不能一律写成 manual，否则无法区分 AI 预填与纯手工录入。
 * 过期日期解析交给 CalculateExpiryStatus 统一口径，缺失则保留 null 由识别端标 UNKNOWN。
 */
class ConfirmCandidate {
    operator fun invoke(
        candidate: MedicineCandidate,
        confirmedName: String,
        confirmedProductionDate: String? = candidate.productionDate,
        confirmedExpiryDate: String? = candidate.expiryDate,
        source: String = "",
    ): PackInput {
        val name = confirmedName.trim()
        require(name.isNotEmpty()) { "药品名称不能为空，请重新录入" }
        return PackInput(
            name = name,
            productionDate = confirmedProductionDate?.trim()?.ifEmpty { null },
            expiryDate = confirmedExpiryDate?.trim()?.ifEmpty { null },
            traceCode = candidate.traceCode?.trim()?.ifEmpty { null },
            source = source.ifBlank { inferSource(candidate) },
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
