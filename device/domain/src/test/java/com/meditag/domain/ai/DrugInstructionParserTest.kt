package com.meditag.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 说明书响应解析：白名单、代码围栏、置信度限幅、超长/非法值丢弃。 */
class DrugInstructionParserTest {

    @Test
    fun `parses whitelisted sections and confidence`() {
        val json = """
            {"name":"阿托伐他汀钙片","spec":"20mg","indications":"用于高胆固醇血症",
             "usage":"口服，遵医嘱或按说明书服用","precautions":"肝功能异常者慎用，定期复查",
             "confidence":0.86,"extra":"忽略我"}
        """.trimIndent()

        val instruction = DrugInstructionParser.parse(json)!!

        assertEquals("阿托伐他汀钙片", instruction.name)
        assertEquals("20mg", instruction.spec)
        assertEquals("肝功能异常者慎用，定期复查", instruction.precautions)
        assertEquals(0.86f, instruction.confidence, 0.0001f)
        assertNull(instruction.field("extra"))
        assertTrue(instruction.hasContent())
    }

    @Test
    fun `strips markdown fences and leading prose`() {
        val raw = "以下是整理结果：\n```json\n{\"name\":\"布洛芬缓释胶囊\",\"confidence\":0.9}\n```"

        assertEquals("布洛芬缓释胶囊", DrugInstructionParser.parse(raw)?.name)
    }

    @Test
    fun `rejects non JSON and non object responses`() {
        assertNull(DrugInstructionParser.parse("抱歉，我无法回答"))
        assertNull(DrugInstructionParser.parse("[1,2,3]"))
    }

    @Test
    fun `clamps invalid confidence to zero`() {
        assertEquals(0f, DrugInstructionParser.parse("""{"name":"布洛芬","confidence":95}""")!!.confidence, 0.0001f)
        assertEquals(0f, DrugInstructionParser.parse("""{"name":"布洛芬"}""")!!.confidence, 0.0001f)
        assertEquals(1f, DrugInstructionParser.parse("""{"name":"布洛芬","confidence":1}""")!!.confidence, 0.0001f)
    }

    @Test
    fun `drops oversized, null and non string fields`() {
        val longText = "注意".repeat(200)
        val json = """{"name":null,"spec":12,"precautions":"$longText","storage":"密封保存"}"""

        val instruction = DrugInstructionParser.parse(json)!!

        assertNull(instruction.name)
        assertNull(instruction.spec)
        assertNull(instruction.precautions)
        assertEquals("密封保存", instruction.storage)
    }

    @Test
    fun `empty object has no displayable content`() {
        assertFalse(DrugInstructionParser.parse("{}")!!.hasContent())
    }
}
