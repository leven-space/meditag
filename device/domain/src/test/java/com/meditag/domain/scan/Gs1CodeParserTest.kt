package com.meditag.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 码内确定性日期解析：GS1 三种写法 + 世纪窗口 + 非法值必须丢弃。 */
class Gs1CodeParserTest {

    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun `parses parenthesised GS1 with expiry and batch`() {
        val parsed = Gs1CodeParser.parse("(01)06901234567892(17)270301(10)B2401", today)

        assertEquals("06901234567892", parsed.gtin)
        assertEquals("2027-03", parsed.expiryDate)
        assertNull(parsed.productionDate)
        assertEquals("B2401", parsed.batch)
        assertTrue(parsed.hasDates)
    }

    @Test
    fun `parses production date from AI 11`() {
        val parsed = Gs1CodeParser.parse("(01)06901234567892(11)250315(17)270301", today)

        assertEquals("2025-03", parsed.productionDate)
        assertEquals("2027-03", parsed.expiryDate)
    }

    @Test
    fun `parses FNC1 and GS separated form`() {
        val raw = "]d20106901234567892\u001D17270301\u001D10B2401"

        val parsed = Gs1CodeParser.parse(raw, today)

        assertEquals("06901234567892", parsed.gtin)
        assertEquals("2027-03", parsed.expiryDate)
        assertEquals("B2401", parsed.batch)
    }

    @Test
    fun `parses fixed width form without separators`() {
        val parsed = Gs1CodeParser.parse("01069012345678921727030110B2401", today)

        assertEquals("06901234567892", parsed.gtin)
        assertEquals("2027-03", parsed.expiryDate)
    }

    @Test
    fun `century follows GS1 50 year window`() {
        assertEquals("2049-01", Gs1CodeParser.normalizeGs1Date("490131", today))
        assertEquals("1976-01", Gs1CodeParser.normalizeGs1Date("760131", today))
    }

    @Test
    fun `day 00 means end of month and is accepted`() {
        assertEquals("2027-04", Gs1CodeParser.normalizeGs1Date("270400", today))
    }

    @Test
    fun `rejects malformed dates`() {
        assertNull(Gs1CodeParser.normalizeGs1Date("271301", today))
        assertNull(Gs1CodeParser.normalizeGs1Date("270332", today))
        assertNull(Gs1CodeParser.normalizeGs1Date("2703", today))
        assertNull(Gs1CodeParser.normalizeGs1Date("27030X", today))
    }

    @Test
    fun `plain EAN13 yields no dates`() {
        val parsed = Gs1CodeParser.parse("6901234567890", today)

        assertNull(parsed.expiryDate)
        assertNull(parsed.productionDate)
        assertFalse(parsed.hasDates)
        assertNull(parsed.gtin)
    }

    @Test
    fun `accepts full width parentheses used by OCR`() {
        val parsed = Gs1CodeParser.parse("（01）06901234567892（17）270301", today)

        assertEquals("2027-03", parsed.expiryDate)
        assertEquals("06901234567892", parsed.gtin)
    }
}
