package com.meditag.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RecognitionResponseParserTest {

    @Test
    fun `parses per field value and confidence from v3 json`() {
        val raw = """
            {"name":{"value":"阿托伐他汀钙片","confidence":0.96},
             "productionDate":{"value":"2025-03","confidence":0.9},
             "expiryDate":{"value":"2027-03","confidence":0.88},
             "traceCode":{"value":"6901234567890","confidence":0.7}}
        """.trimIndent()

        val candidate = RecognitionResponseParser.parse(raw)

        assertEquals("阿托伐他汀钙片", candidate.name)
        assertEquals(0.96f, candidate.nameConfidence, 0.0001f)
        assertEquals("2025-03", candidate.productionDate)
        assertEquals(0.9f, candidate.productionDateConfidence, 0.0001f)
        assertEquals("2027-03", candidate.expiryDate)
        assertEquals(0.88f, candidate.expiryDateConfidence, 0.0001f)
        assertEquals("6901234567890", candidate.traceCode)
        assertEquals(0.7f, candidate.traceCodeConfidence, 0.0001f)
    }

    @Test
    fun `evidence frame indexes are parsed and invalid values are dropped`() {
        val raw = """
            {"name":{"value":"阿托伐他汀钙片","confidence":0.96,"frame":1},
             "productionDate":{"value":"2025-03","confidence":0.9,"frame":"2"},
             "expiryDate":{"value":"2027-03","confidence":0.88,"frame":9},
             "traceCode":{"value":"6901234567890","confidence":0.7,"frame":2.5}}
        """.trimIndent()

        val candidate = RecognitionResponseParser.parse(raw)

        assertEquals(1, candidate.nameFrame)
        assertEquals("数字字符串也接受", 2, candidate.productionDateFrame)
        assertNull("越界序号丢弃", candidate.expiryDateFrame)
        assertNull("非整数序号丢弃", candidate.traceCodeFrame)
    }

    @Test
    fun `missing evidence frame stays null`() {
        val candidate = RecognitionResponseParser.parse(
            """{"name":{"value":"阿莫西林胶囊","confidence":0.9}}""",
        )

        assertEquals("阿莫西林胶囊", candidate.name)
        assertNull(candidate.nameFrame)
    }

    @Test
    fun `null values are dropped without inventing content`() {
        val raw = """
            {"name":{"value":null,"confidence":0},
             "productionDate":{"value":"","confidence":0.2},
             "expiryDate":{"value":"2027-03","confidence":0.9},
             "traceCode":{"value":null,"confidence":0}}
        """.trimIndent()

        val candidate = RecognitionResponseParser.parse(raw)

        assertNull(candidate.name)
        assertNull(candidate.productionDate)
        assertEquals("2027-03", candidate.expiryDate)
        assertNull(candidate.traceCode)
    }

    @Test
    fun `plain string fields are accepted with zero confidence so they are never prefilled`() {
        val candidate = RecognitionResponseParser.parse(
            """{"name":"阿莫西林胶囊","expiryDate":"2027-03"}""",
        )

        assertEquals("阿莫西林胶囊", candidate.name)
        assertEquals(0f, candidate.nameConfidence, 0.0001f)
        assertEquals("2027-03", candidate.expiryDate)
        assertEquals(0f, candidate.expiryDateConfidence, 0.0001f)
    }

    @Test
    fun `confidence out of range is treated as zero instead of clamped`() {
        val candidate = RecognitionResponseParser.parse(
            """{"name":{"value":"阿莫西林胶囊","confidence":95},"expiryDate":{"value":"2027-03","confidence":-0.2}}""",
        )

        assertEquals(0f, candidate.nameConfidence, 0.0001f)
        assertEquals(0f, candidate.expiryDateConfidence, 0.0001f)
    }

    @Test
    fun `confidence as numeric string is accepted`() {
        val candidate = RecognitionResponseParser.parse(
            """{"name":{"value":"阿莫西林胶囊","confidence":"0.85"}}""",
        )

        assertEquals(0.85f, candidate.nameConfidence, 0.0001f)
    }

    @Test
    fun `date variants normalize to year month`() {
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027-03"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027-3"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027/03"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027.03"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027年3月"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027年03月"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027-03-15"))
        assertEquals("2027-03", RecognitionResponseParser.normalizeDate("2027年3月15日"))
        assertNull(RecognitionResponseParser.normalizeDate("2027-13"))
        assertNull(RecognitionResponseParser.normalizeDate("2027-00"))
        assertNull(RecognitionResponseParser.normalizeDate("2027"))
        assertNull(RecognitionResponseParser.normalizeDate("24个月"))
        assertNull(RecognitionResponseParser.normalizeDate("1800-01"))
    }

    @Test
    fun `invalid dates drop the field instead of guessing`() {
        val candidate = RecognitionResponseParser.parse(
            """{"name":{"value":"药","confidence":0.9},"expiryDate":{"value":"2027-13","confidence":0.9},"productionDate":{"value":"2025-03-31","confidence":0.8}}""",
        )

        assertNull(candidate.expiryDate)
        assertEquals("2025-03", candidate.productionDate)
    }

    @Test
    fun `oversized text and invalid trace code are dropped`() {
        val longName = "药".repeat(121)
        val candidate = RecognitionResponseParser.parse(
            """{"name":{"value":"$longName","confidence":0.9},"traceCode":{"value":"12","confidence":0.9}}""",
        )

        assertNull(candidate.name)
        assertNull(candidate.traceCode)
    }

    @Test
    fun `trace code whitespace is stripped`() {
        val candidate = RecognitionResponseParser.parse(
            """{"traceCode":{"value":" 81234 56789 0123456789 ","confidence":0.8}}""",
        )

        assertEquals("81234567890123456789", candidate.traceCode)
    }

    @Test
    fun `markdown code fence and surrounding prose are stripped`() {
        val fenced = "```json\n{\"name\":{\"value\":\"布洛芬\",\"confidence\":0.9}}\n```"
        val prose = "识别结果如下：\n{\"name\":{\"value\":\"布洛芬\",\"confidence\":0.9}}\n请核对。"

        assertEquals("布洛芬", RecognitionResponseParser.parse(fenced).name)
        assertEquals("布洛芬", RecognitionResponseParser.parse(prose).name)
    }

    @Test
    fun `non object response throws parse exception`() {
        listOf("", "好的", "[{\"name\":\"x\"}]", "null").forEach { raw ->
            try {
                RecognitionResponseParser.parse(raw)
                fail("应拒绝非 JSON 对象：$raw")
            } catch (e: RecognitionParseException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }
}
