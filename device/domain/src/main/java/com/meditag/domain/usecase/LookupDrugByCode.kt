package com.meditag.domain.usecase

import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.scan.Gs1CodeParser
import java.time.LocalDate

/** 一次扫码查询同时产出「表单候选」与「说明书要点」，避免为同一扫码发两次模型请求。 */
data class DrugLookupResult(
    val code: String,
    val candidate: MedicineCandidate,
    val instruction: DrugInstruction?,
)

/**
 * 扫码识别用例（纯 JVM，可单测）：
 * 1. 端侧确定性解析 GS1 码内 `(11)/(17)` 日期（置信度 1）；
 * 2. 实时查药品信息/说明书要点；模型自报置信度达标才把通用名作为候选（低于阈值不预填）；
 * 3. `traceCode` 原样回填（硬件读码结果，可信度 1）。
 *
 * 「只扫到一个 69 码、查不出药名」时返回的候选只有 traceCode，界面据此给「请补填药名」而不是假成功。
 */
class LookupDrugByCode(
    private val repository: DrugInfoRepository,
    private val minNameConfidence: Float = MIN_NAME_CONFIDENCE,
) {
    suspend operator fun invoke(
        code: String,
        today: LocalDate = LocalDate.now(),
    ): DrugLookupResult {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) throw AiRecognitionException("未读取到条码，请重试")
        val parsed = Gs1CodeParser.parse(trimmed, today)
        // 低置信度时连「药品名称」这一栏都不展示：宁可不给，也不能把猜出来的药名当说明书摆给老人看
        val instruction = repository.lookup(code = trimmed)
            ?.let { if (it.confidence < minNameConfidence) it.copy(name = null) else it }
            ?.takeIf { it.hasContent() }
        val name = instruction?.name?.takeIf { it.isNotBlank() }
        val candidate = MedicineCandidate(
            name = name,
            nameConfidence = if (name != null) instruction.confidence else 0f,
            productionDate = parsed.productionDate,
            productionDateConfidence = if (parsed.productionDate != null) 1f else 0f,
            expiryDate = parsed.expiryDate,
            expiryDateConfidence = if (parsed.expiryDate != null) 1f else 0f,
            traceCode = trimmed,
            traceCodeConfidence = 1f,
        )
        return DrugLookupResult(code = trimmed, candidate = candidate, instruction = instruction)
    }

    private companion object {
        /** 与 RecognizeMedicine 的低置信度红线一致：不达 0.5 不预填药名。 */
        const val MIN_NAME_CONFIDENCE = 0.5f
    }
}
