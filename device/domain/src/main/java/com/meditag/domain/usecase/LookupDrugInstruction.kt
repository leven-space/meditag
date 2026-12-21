package com.meditag.domain.usecase

import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DrugInfoRepository

/**
 * 查说明书用例（纯 JVM，可单测）：至少要有药名或包装码；空结果（没有任何要点）视为「没查到」。
 * 与「AI 候选预填」解耦：本用例只负责展示用说明书，不写档案、不写 NFC 标签。
 */
class LookupDrugInstruction(
    private val repository: DrugInfoRepository,
) {
    suspend operator fun invoke(name: String? = null, code: String? = null): DrugInstruction? {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCode = code?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName == null && cleanCode == null) {
            throw AiRecognitionException("请先填写药名或扫描包装码")
        }
        return repository.lookup(cleanName, cleanCode)
            ?.let { if (it.confidence < MIN_CONFIDENCE) it.copy(name = null) else it }
            ?.takeIf { it.hasContent() }
    }

    private companion object {
        /** 与识别低置信度红线一致：把握不足时连药品名称栏都不展示。 */
        const val MIN_CONFIDENCE = 0.5f
    }
}
