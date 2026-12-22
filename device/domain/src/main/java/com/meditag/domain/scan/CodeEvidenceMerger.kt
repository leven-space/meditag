package com.meditag.domain.scan

import com.meditag.domain.model.MedicineCandidate
import java.time.LocalDate

/** 由条码证据支撑、可回填或产生冲突的字段。 */
enum class CodeBackedField {
    EXPIRY_DATE,
    PRODUCTION_DATE,
    TRACE_CODE,
}

/** 码内值与 AI 高置信值不一致：保留双方，结果页必须提示「待人工核对」，绝不静默二选一。 */
data class CodeFieldConflict(
    val field: CodeBackedField,
    val aiValue: String?,
    val codeValue: String,
)

/** 一次实时读到的码证据（含 GS1 解析结果）。 */
data class CodeEvidence(
    val rawCode: String,
    val format: String,
    val kind: BarcodeKind,
    val parsed: Gs1CodeParser.ParsedCode,
    val atMs: Long,
) {
    companion object {
        fun from(result: BarcodeResult, atMs: Long, today: LocalDate = LocalDate.now()): CodeEvidence =
            CodeEvidence(
                rawCode = result.text,
                format = result.format,
                kind = result.kind,
                parsed = Gs1CodeParser.parse(result.text, today),
                atMs = atMs,
            )
    }
}

/** 合并结果：[candidate] 为可直接进表单/确认页的候选，[conflicts] 需在 UI 显式标注人工核对。 */
data class MergedCodeEvidence(
    val candidate: MedicineCandidate,
    val evidence: CodeEvidence,
    val appliedFields: Set<CodeBackedField>,
    val conflicts: List<CodeFieldConflict>,
) {
    val hasConflict: Boolean get() = conflicts.isNotEmpty()
}

/**
 * 码证据 × AI 候选合并策略（纯 JVM，关键逻辑必须有单测）：
 *
 * 1. 码内 GS1 日期、追溯码是**确定性证据**（置信度 1），但只在 AI 对应字段为空或低置信
 *    （< [LOW_CONFIDENCE_THRESHOLD]）时回填，避免码的月精度覆盖模型读出的日精度等更细结果；
 * 2. AI 高置信值与码内值不一致时**不覆盖**，两个值都保留并记入 [MergedCodeEvidence.conflicts]，
 *    由老人在确认页人工核对（最终入库永远以人工确认为准）；
 * 3. 药名/规格/厂家不从条码猜测（商品码无这些信息，GS1 也不含），保持 AI 结果；
 * 4. 同一码重复到达由调用方去重，本合并器保持无状态、可对同一输入重复计算。
 */
object CodeEvidenceMerger {

    const val LOW_CONFIDENCE_THRESHOLD = 0.5f

    fun merge(
        candidate: MedicineCandidate,
        evidence: CodeEvidence,
        lowConfidenceThreshold: Float = LOW_CONFIDENCE_THRESHOLD,
    ): MergedCodeEvidence {
        val applied = mutableSetOf<CodeBackedField>()
        val conflicts = mutableListOf<CodeFieldConflict>()
        var out = candidate

        evidence.parsed.expiryDate?.let { codeDate ->
            val aiDate = candidate.expiryDate
            when (val decision = mergeDate(aiDate, candidate.expiryDateConfidence, codeDate, lowConfidenceThreshold)) {
                is FieldDecision.Apply -> {
                    out = out.copy(expiryDate = decision.value, expiryDateConfidence = 1f)
                    applied += CodeBackedField.EXPIRY_DATE
                }

                is FieldDecision.Conflict -> conflicts += CodeFieldConflict(
                    CodeBackedField.EXPIRY_DATE,
                    aiDate,
                    codeDate,
                )

                FieldDecision.Keep -> Unit
            }
        }

        evidence.parsed.productionDate?.let { codeDate ->
            val aiDate = candidate.productionDate
            when (val decision = mergeDate(aiDate, candidate.productionDateConfidence, codeDate, lowConfidenceThreshold)) {
                is FieldDecision.Apply -> {
                    out = out.copy(productionDate = decision.value, productionDateConfidence = 1f)
                    applied += CodeBackedField.PRODUCTION_DATE
                }

                is FieldDecision.Conflict -> conflicts += CodeFieldConflict(
                    CodeBackedField.PRODUCTION_DATE,
                    aiDate,
                    codeDate,
                )

                FieldDecision.Keep -> Unit
            }
        }

        // 追溯码：仅追溯类码（或解析出 GS1 结构）才作为追溯证据；普通商品码不写 traceCode。
        val traceValue = traceEvidenceValue(evidence)
        if (traceValue != null) {
            val aiTrace = candidate.traceCode
            when (val decision = mergeTrace(aiTrace, candidate.traceCodeConfidence, traceValue, lowConfidenceThreshold)) {
                is FieldDecision.Apply -> {
                    out = out.copy(traceCode = decision.value, traceCodeConfidence = 1f)
                    applied += CodeBackedField.TRACE_CODE
                }

                is FieldDecision.Conflict -> conflicts += CodeFieldConflict(
                    CodeBackedField.TRACE_CODE,
                    aiTrace,
                    traceValue,
                )

                FieldDecision.Keep -> Unit
            }
        }

        return MergedCodeEvidence(out, evidence, applied, conflicts)
    }

    /** 码内可作为追溯码的值：追溯类码直接用原文；GS1 码优先取 AI(21) 序列号，否则退回原文。 */
    private fun traceEvidenceValue(evidence: CodeEvidence): String? {
        if (evidence.kind == BarcodeKind.TRACE_CODE) return evidence.rawCode.trim().takeIf { it.isNotEmpty() }
        // 商品码即便带 GS1 日期也不冒充追溯码；只有解析出批号/日期等 GS1 结构且码本身被分类为 OTHER 时，
        // 仍不提取 trace（保守），追溯码以 TraceCodeDetector 的分类为准。
        return null
    }

    private sealed interface FieldDecision {
        data class Apply(val value: String) : FieldDecision
        data class Conflict(val aiValue: String?) : FieldDecision
        data object Keep : FieldDecision
    }

    private fun mergeDate(
        aiValue: String?,
        aiConfidence: Float,
        codeValue: String,
        threshold: Float,
    ): FieldDecision {
        val ai = aiValue?.trim().orEmpty()
        if (ai.isEmpty()) return FieldDecision.Apply(codeValue)
        if (datesEquivalent(ai, codeValue)) return FieldDecision.Keep
        return if (aiConfidence < threshold) {
            FieldDecision.Apply(codeValue)
        } else {
            FieldDecision.Conflict(ai)
        }
    }

    private fun mergeTrace(
        aiValue: String?,
        aiConfidence: Float,
        codeValue: String,
        threshold: Float,
    ): FieldDecision {
        val ai = aiValue?.trim().orEmpty()
        if (ai.isEmpty()) return FieldDecision.Apply(codeValue)
        if (traceEquivalent(ai, codeValue)) return FieldDecision.Keep
        return if (aiConfidence < threshold) FieldDecision.Apply(codeValue) else FieldDecision.Conflict(ai)
    }

    /** 码日期为 YYYY-MM；AI 可能给 YYYY-MM 或 YYYY-MM-DD，按前 7 位月份比较。 */
    internal fun datesEquivalent(aiDate: String, codeMonth: String): Boolean {
        val aiMonth = aiDate.trim().take(7)
        return aiMonth == codeMonth
    }

    /**
     * 追溯码等价判断：GS1 原文可能含 `(01)gtin(21)serial`，AI 可能只给 20 位序列号。
     * 数字归一化后相等，或较短的数字串（≥8 位）被较长串包含，即视为同一码，避免假冲突。
     */
    internal fun traceEquivalent(ai: String, code: String): Boolean {
        val a = digits(ai)
        val b = digits(code)
        if (a.isEmpty() || b.isEmpty()) {
            return ai.replace(WHITESPACE, "") == code.replace(WHITESPACE, "")
        }
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.length >= MIN_SERIAL_CONTAIN_LEN && long.contains(short)
    }

    private fun digits(s: String): String = s.filter(Char::isDigit)

    private val WHITESPACE = Regex("""\s+""")
    private const val MIN_SERIAL_CONTAIN_LEN = 8
}
