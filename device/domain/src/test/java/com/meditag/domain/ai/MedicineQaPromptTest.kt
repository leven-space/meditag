package com.meditag.domain.ai

import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.MedicineQaContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MedicineQaPromptTest {

    private val today = LocalDate.of(2026, 12, 21)

    private val instruction = DrugInstruction(
        name = "阿托伐他汀钙片",
        spec = "20mg",
        usage = "口服，每日一次，每次一片",
        contraindications = "对本品过敏者禁用",
        precautions = "定期检查肝功能",
    )

    @Test
    fun `prompt embeds recognized info expiry status and instruction sections`() {
        val prompt = MedicineQaPrompt.system(
            MedicineQaContext(
                name = "阿托伐他汀钙片",
                productionDate = "2025-03",
                expiryDate = "2027-03",
                traceCode = "6901234567890",
                instruction = instruction,
                fromVideo = true,
                today = today,
            ),
        )

        assertTrue(prompt.contains("- 药品名称：阿托伐他汀钙片"))
        assertTrue(prompt.contains("- 生产日期：2025-03"))
        assertTrue(prompt.contains("- 有效期至：2027-03（在有效期内）"))
        assertTrue(prompt.contains("- 追溯码：6901234567890"))
        assertTrue(prompt.contains("- 识别来源：药盒 360° 视频关键帧"))
        assertTrue(prompt.contains("- 今天日期：2026-12-21"))
        assertTrue(prompt.contains("- 规格：20mg"))
        assertTrue(prompt.contains("- 用法用量：口服，每日一次，每次一片"))
        assertTrue(prompt.contains("- 禁忌：对本品过敏者禁用"))
        assertTrue(prompt.contains("- 注意事项：定期检查肝功能"))
    }

    @Test
    fun `prompt locks safety rules against guessing diagnosis and prescriptions`() {
        val prompt = MedicineQaPrompt.system(MedicineQaContext(name = "布洛芬", today = today))

        assertTrue(prompt.contains("只根据下方提供的【药品识别信息】和【药品说明书要点】"))
        assertTrue(prompt.contains("资料里没有写的内容不要编造"))
        assertTrue(prompt.contains("不做疾病诊断，不给个人化处方"))
        assertTrue(prompt.contains("不建议用户自行加减药量"))
        assertTrue(prompt.contains("不要使用 Markdown、表格或编号列表"))
        assertTrue(prompt.contains("一般 2 到 4 句话"))
    }

    @Test
    fun `expiry status is precomputed with domain rules`() {
        val expired = MedicineQaPrompt.system(
            MedicineQaContext(name = "布洛芬", expiryDate = "2026-01", today = today),
        )
        val expiring = MedicineQaPrompt.system(
            MedicineQaContext(name = "布洛芬", expiryDate = "2027-01", today = today),
        )
        val unknown = MedicineQaPrompt.system(
            MedicineQaContext(name = "布洛芬", expiryDate = "不详", today = today),
        )

        assertTrue(expired.contains("2026-01（已过期，请勿服用）"))
        assertTrue(expiring.contains("2027-01（即将过期（3 个月内到期））"))
        assertTrue(unknown.contains("不详（无法判断有效期，请核对药盒）"))
    }

    @Test
    fun `missing instruction tells model to admit no material instead of inventing`() {
        val prompt = MedicineQaPrompt.system(MedicineQaContext(name = "布洛芬", today = today))

        assertTrue(prompt.contains("说明书要点暂未查到"))
        assertFalse(prompt.contains("- 用法用量："))
    }

    @Test
    fun `user question is trimmed and prompt version is locked`() {
        assertEquals("这个药怎么吃？", MedicineQaPrompt.user("  这个药怎么吃？ "))
        assertEquals("v1", MedicineQaPrompt.VERSION)
    }
}
