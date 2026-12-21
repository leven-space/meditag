package com.meditag.domain.nfc

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.Pack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NfcMedicinePayloadTest {

    @Test
    fun `round trip keeps name spec producer dates trace and board label`() {
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
            boardLabel = "1/3",
        )

        val decoded = NfcMedicinePayload.decode(payload.encode())

        assertEquals(payload, decoded)
    }

    @Test
    fun `encoded payload is compact utf8 json with nullable fields omitted`() {
        val encoded = NfcMedicinePayload(name = "布洛芬", expiryDate = "2027-03").encode()

        assertEquals("""{"v":1,"n":"布洛芬","e":"2027-03"}""", encoded)
        assertTrue("典型中文载荷应能放进 NTAG213 的约 137 字节 NDEF 空间", encoded.toByteArray().size <= 60)
    }

    @Test
    fun `from pack attaches board label like 1 of 3`() {
        val drug = Drug(id = "d1", name = "阿莫西林胶囊", spec = "0.25g", producer = "哈药")
        val pack = Pack(
            id = "p1",
            drugId = "d1",
            productionDate = "2025-01",
            expiryDate = "2027-01",
            traceCode = "81234567890123456789",
            boards = listOf(Board("b1", 1), Board("b2", 2), Board("b3", 3)),
        )

        val payload = NfcMedicinePayload.fromPack(drug, pack, pack.boards[1])

        assertEquals("阿莫西林胶囊", payload.name)
        assertEquals("0.25g", payload.spec)
        assertEquals("哈药", payload.producer)
        assertEquals("2025-01", payload.productionDate)
        assertEquals("2027-01", payload.expiryDate)
        assertEquals("81234567890123456789", payload.traceCode)
        assertEquals("2/3", payload.boardLabel)
    }

    @Test
    fun `legacy uid text unrelated text and old style payload are rejected`() {
        assertNull("不再兼容纯 UID 标签", NfcMedicinePayload.decode("04A1B2C3D4E5F6"))
        assertNull(NfcMedicinePayload.decode(""))
        assertNull(NfcMedicinePayload.decode(null))
        assertNull(NfcMedicinePayload.decode("不是标签内容"))
        assertNull(NfcMedicinePayload.decode("""{"foo":"bar"}"""))
        assertNull(NfcMedicinePayload.decode("""[1,2,3]"""))
    }

    @Test
    fun `unknown version or blank name is rejected`() {
        assertNull(NfcMedicinePayload.decode("""{"v":2,"n":"布洛芬"}"""))
        assertNull(NfcMedicinePayload.decode("""{"v":1,"n":"   "}"""))
        assertNull(NfcMedicinePayload.decode("""{"v":1}"""))
    }

    @Test
    fun `invalid dates and board label are dropped on decode while name survives`() {
        val decoded = NfcMedicinePayload.decode(
            """{"v":1,"n":"布洛芬","e":"2027/03","p":"2025-01","b":"3/2"}""",
        )

        assertEquals("布洛芬", decoded?.name)
        assertNull("日期格式不符合标签契约时丢弃（识别端按 UNKNOWN 处理）", decoded?.expiryDate)
        assertEquals("2025-01", decoded?.productionDate)
        assertNull("板号超过总板数视为非法并丢弃", decoded?.boardLabel)
    }

    @Test
    fun `encode candidates degrade by dropping producer then board while keeping core fields`() {
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药有限公司",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
            boardLabel = "2/3",
        )

        val candidates = payload.encodeCandidates()

        assertEquals("容量从大到小应提供三个候选版本", 3, candidates.size)
        assertTrue(candidates[0].contains("\"m\""))
        assertTrue(candidates[0].contains("\"b\""))
        assertFalse("第二候选优先省略厂家", candidates[1].contains("\"m\""))
        assertTrue("第二候选保留板号", candidates[1].contains("\"b\""))
        assertFalse("第三候选同时省略厂家和板号", candidates[2].contains("\"m\""))
        assertFalse(candidates[2].contains("\"b\""))
        listOf("n", "s", "p", "e", "t").forEach { key ->
            candidates.forEach { text ->
                assertTrue("降级不得丢掉核心字段 $key", text.contains("\"$key\""))
            }
        }
        val minimal = NfcMedicinePayload.decode(candidates[2])
        assertEquals("阿托伐他汀钙片", minimal?.name)
        assertEquals("20mg", minimal?.spec)
        assertEquals("2025-03", minimal?.productionDate)
        assertEquals("2027-03", minimal?.expiryDate)
        assertEquals("6901234567890", minimal?.traceCode)
        assertNull(minimal?.producer)
        assertNull(minimal?.boardLabel)
    }

    @Test
    fun `payload without producer or board has single candidate`() {
        val candidates = NfcMedicinePayload(name = "布洛芬", expiryDate = "2027-03").encodeCandidates()

        assertEquals(1, candidates.size)
    }

    @Test
    fun `blank name cannot be encoded`() {
        try {
            NfcMedicinePayload(name = "  ").encode()
            fail("空药名不应编码成功")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("不能为空"))
        }
    }

    @Test
    fun `over long name cannot be encoded`() {
        try {
            NfcMedicinePayload(name = "药".repeat(121)).encode()
            fail("超长药名不应编码成功")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("过长"))
        }
    }
}
