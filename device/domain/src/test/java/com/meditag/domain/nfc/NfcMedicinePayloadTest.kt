package com.meditag.domain.nfc

import com.meditag.domain.model.Medicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NfcMedicinePayloadTest {

    @Test
    fun `round trip keeps name dates and trace code`() {
        val payload = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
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
    fun `from medicine and back to medicine`() {
        val medicine = Medicine(
            id = "m1",
            name = "阿莫西林胶囊",
            productionDate = "2025-01",
            expiryDate = "2027-01",
            traceCode = "81234567890123456789",
            source = "ai_candidate",
        )

        val decoded = NfcMedicinePayload.decode(NfcMedicinePayload.fromMedicine(medicine).encode())!!
        val restored = decoded.toMedicine(uid = "04A1B2C3")

        assertEquals("阿莫西林胶囊", restored.name)
        assertEquals("2025-01", restored.productionDate)
        assertEquals("2027-01", restored.expiryDate)
        assertEquals("81234567890123456789", restored.traceCode)
        assertEquals("04A1B2C3", restored.nfcUid)
        assertEquals(NfcMedicinePayload.SOURCE_TAG, restored.source)
    }

    @Test
    fun `legacy uid text and unrelated text are not treated as payload`() {
        assertNull(NfcMedicinePayload.decode("04A1B2C3D4E5F6"))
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
    fun `invalid dates are dropped on decode while name survives`() {
        val decoded = NfcMedicinePayload.decode("""{"v":1,"n":"布洛芬","e":"2027/03","p":"2025-01"}""")

        assertEquals("布洛芬", decoded?.name)
        assertNull("日期格式不符合标签契约时丢弃（识别端按 UNKNOWN 处理）", decoded?.expiryDate)
        assertEquals("2025-01", decoded?.productionDate)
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
