package com.meditag.domain.scan

import com.meditag.domain.model.MedicineCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CodeEvidenceMergerTest {

    private val today = LocalDate.of(2026, 12, 22)

    private fun evidence(
        text: String,
        kind: BarcodeKind = BarcodeKind.TRACE_CODE,
        format: String = "GS1_DATAMATRIX",
    ): CodeEvidence = CodeEvidence.from(
        result = BarcodeResult(text = text, format = format, kind = kind),
        atMs = 0L,
        today = today,
    )

    private val gs1WithDates = "(01)06901234567892(11)260115(17)270301(10)B2401(21)12345678901234567890"

    @Test
    fun emptyAiFieldsAreFilledByCodeWithFullConfidence() {
        val result = CodeEvidenceMerger.merge(MedicineCandidate(), evidence(gs1WithDates))
        assertEquals("2027-03", result.candidate.expiryDate)
        assertEquals(1f, result.candidate.expiryDateConfidence, 1e-6f)
        assertEquals("2026-01", result.candidate.productionDate)
        // 追溯码：TRACE_CODE 分类下直接用原文（原文即完整 GS1 串）。
        assertEquals(gs1WithDates, result.candidate.traceCode)
        assertEquals(1f, result.candidate.traceCodeConfidence, 1e-6f)
        assertTrue(result.appliedFields.containsAll(
            listOf(CodeBackedField.EXPIRY_DATE, CodeBackedField.PRODUCTION_DATE, CodeBackedField.TRACE_CODE),
        ))
        assertFalse(result.hasConflict)
    }

    @Test
    fun lowConfidenceAiDateIsOverwrittenByCode() {
        val ai = MedicineCandidate(expiryDate = "2027-05", expiryDateConfidence = 0.2f)
        val result = CodeEvidenceMerger.merge(ai, evidence(gs1WithDates))
        assertEquals("2027-03", result.candidate.expiryDate)
        assertTrue(result.appliedFields.contains(CodeBackedField.EXPIRY_DATE))
        assertFalse(result.hasConflict)
    }

    @Test
    fun highConfidenceDisagreementProducesConflictAndKeepsAiValue() {
        val ai = MedicineCandidate(expiryDate = "2028-01", expiryDateConfidence = 0.92f)
        val result = CodeEvidenceMerger.merge(ai, evidence(gs1WithDates))
        // 不静默覆盖：候选仍是 AI 值。
        assertEquals("2028-01", result.candidate.expiryDate)
        assertTrue(result.appliedFields.none { it == CodeBackedField.EXPIRY_DATE })
        assertEquals(1, result.conflicts.size)
        val conflict = result.conflicts.single()
        assertEquals(CodeBackedField.EXPIRY_DATE, conflict.field)
        assertEquals("2028-01", conflict.aiValue)
        assertEquals("2027-03", conflict.codeValue)
    }

    @Test
    fun aiFullDateSameMonthIsEquivalentAndKept() {
        val ai = MedicineCandidate(expiryDate = "2027-03-18", expiryDateConfidence = 0.95f)
        val result = CodeEvidenceMerger.merge(ai, evidence(gs1WithDates))
        assertEquals("2027-03-18", result.candidate.expiryDate)
        assertFalse(result.appliedFields.contains(CodeBackedField.EXPIRY_DATE))
        assertFalse(result.conflicts.any { it.field == CodeBackedField.EXPIRY_DATE })
    }

    @Test
    fun traceSerialEmbeddedInGs1IsEquivalent() {
        val ai = MedicineCandidate(
            traceCode = "12345678901234567890",
            traceCodeConfidence = 0.9f,
        )
        val result = CodeEvidenceMerger.merge(ai, evidence(gs1WithDates))
        assertFalse(result.conflicts.any { it.field == CodeBackedField.TRACE_CODE })
        assertFalse(result.appliedFields.contains(CodeBackedField.TRACE_CODE))
    }

    @Test
    fun highConfidenceDifferentTraceCodeConflicts() {
        val ai = MedicineCandidate(traceCode = "99999999999999999999", traceCodeConfidence = 0.95f)
        val result = CodeEvidenceMerger.merge(ai, evidence(gs1WithDates))
        assertEquals("99999999999999999999", result.candidate.traceCode)
        assertTrue(result.conflicts.any { it.field == CodeBackedField.TRACE_CODE })
    }

    @Test
    fun productCodeKindDoesNotBecomeTraceButDatesStillMerge() {
        val code = "(01)06901234567892(17)270301"
        val result = CodeEvidenceMerger.merge(
            MedicineCandidate(),
            evidence(code, kind = BarcodeKind.PRODUCT_CODE, format = "EAN_13"),
        )
        assertEquals("2027-03", result.candidate.expiryDate)
        assertNull(result.candidate.traceCode)
        assertFalse(result.appliedFields.contains(CodeBackedField.TRACE_CODE))
    }

    @Test
    fun plainProductCodeWithoutGs1ChangesNothing() {
        val result = CodeEvidenceMerger.merge(
            MedicineCandidate(name = "某药", nameConfidence = 0.9f),
            evidence("6901234567892", kind = BarcodeKind.PRODUCT_CODE, format = "EAN_13"),
        )
        assertEquals("某药", result.candidate.name)
        assertTrue(result.appliedFields.isEmpty())
        assertFalse(result.hasConflict)
    }
}
