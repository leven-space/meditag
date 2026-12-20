package com.meditag.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecognitionPromptTest {

    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `v3 prompt requires per-field value and confidence json only`() {
        val prompt = RecognitionPrompt.build(today = today)

        assertEquals("v3", RecognitionPrompt.VERSION)
        assertTrue(prompt.contains("只输出一个 JSON 对象"))
        assertTrue(prompt.contains("\"name\":{\"value\""))
        assertTrue(prompt.contains("\"productionDate\":{\"value\""))
        assertTrue(prompt.contains("\"expiryDate\":{\"value\""))
        assertTrue(prompt.contains("\"traceCode\":{\"value\""))
        assertTrue(prompt.contains("每个字段独立给出 value 与 confidence"))
    }

    @Test
    fun `prompt forbids guessing and deriving expiry from production date plus months`() {
        val prompt = RecognitionPrompt.build(today = today)

        assertTrue(prompt.contains("绝不猜测或编造"))
        assertTrue(prompt.contains("绝不用生产日期加月数自行推算到期日"))
        assertTrue(prompt.contains("有效期至 2027 年 3 月"))
        assertTrue(prompt.contains("2027-03"))
        assertTrue(prompt.contains("批准文号、批号"))
        assertTrue(prompt.contains("0.8"))
        assertTrue(prompt.contains("0.3"))
    }

    @Test
    fun `prompt embeds today so relative years can be interpreted`() {
        assertTrue(RecognitionPrompt.build(today = today).contains("今天是 2026-12-20"))
    }

    @Test
    fun `faces are labelled in upload order and missing faces are skipped`() {
        val prompt = RecognitionPrompt.build(
            faces = listOf("正面", " ", "背面", "底面"),
            today = today,
        )

        assertTrue(prompt.contains("【照片顺序】\n第1张：正面\n第2张：背面\n第3张：底面"))
        assertFalse(prompt.contains("第4张"))
        assertFalse(prompt.contains("本次没有照片"))
    }

    @Test
    fun `codes are listed once as trusted packaging data`() {
        val prompt = RecognitionPrompt.build(
            faces = listOf("正面"),
            codes = listOf("6901234567890", " 6901234567890 ", "81234567890123456789"),
            today = today,
        )

        assertTrue(prompt.contains("【包装码数据（设备端扫码得到，可信）】\n6901234567890\n81234567890123456789"))
        assertEquals(1, Regex("6901234567890").findAll(prompt).count())
    }

    @Test
    fun `code-only prompt switches to packaging code mode`() {
        val prompt = RecognitionPrompt.build(codes = listOf("6901234567890"), today = today)

        assertTrue(prompt.contains("本次没有照片，只提供了下方包装码文本"))
        assertTrue(prompt.contains("traceCode 必须原样填回该包装码"))
        assertFalse(prompt.contains("【照片顺序】"))
    }
}
