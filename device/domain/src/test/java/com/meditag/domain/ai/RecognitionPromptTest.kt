package com.meditag.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecognitionPromptTest {

    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `v5 prompt requires per-field value confidence and evidence frame json only`() {
        val prompt = RecognitionPrompt.build(today = today)

        assertEquals("v5", RecognitionPrompt.VERSION)
        assertTrue(prompt.contains("只输出一个 JSON 对象"))
        assertTrue(prompt.contains("\"name\":{\"value\":\"药品通用名\",\"confidence\":0.0,\"frame\":1}"))
        assertTrue(prompt.contains("\"productionDate\":{\"value\":\"YYYY-MM\",\"confidence\":0.0,\"frame\":1}"))
        assertTrue(prompt.contains("\"expiryDate\":{\"value\":\"YYYY-MM\",\"confidence\":0.0,\"frame\":1}"))
        assertTrue(prompt.contains("\"traceCode\":{\"value\":\"追溯码或条形码\",\"confidence\":0.0,\"frame\":1}"))
        assertTrue(prompt.contains("每个字段独立给出 value、confidence 与 frame"))
        assertTrue(prompt.contains("从 1 开始"))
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
    fun `video frames are labelled in time order with rotation explanation`() {
        val prompt = RecognitionPrompt.build(
            faces = listOf("正面停留（视频第 1.8 秒）", "旋转中（约 90°）（视频第 4.0 秒）", "背面停留（视频第 11.8 秒）"),
            today = today,
            fromVideo = true,
        )

        assertTrue(prompt.contains("【视频抽帧说明】"))
        assertTrue(prompt.contains("360° 旋转引导视频"))
        assertTrue(prompt.contains("【视频抽帧顺序】\n第1帧：正面停留（视频第 1.8 秒）"))
        assertTrue(prompt.contains("第3帧：背面停留（视频第 11.8 秒）"))
        assertFalse("视频模式不追加照片顺序段", prompt.contains("\n【照片顺序】"))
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
        assertTrue(prompt.contains("所有字段 frame 一律填 null"))
        assertTrue(prompt.contains("traceCode 必须原样填回该包装码"))
        assertFalse("纯码模式不追加照片顺序段", prompt.contains("\n【照片顺序】"))
    }
}
