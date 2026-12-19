package com.meditag.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagUidTest {

    @Test
    fun `硬件字节转大写十六进制`() {
        val bytes = byteArrayOf(0x04, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte())

        assertEquals("04A1B2C3", TagUid.fromBytes(bytes))
    }

    @Test
    fun `空字节返回空串而不是崩溃`() {
        assertEquals("", TagUid.fromBytes(null))
        assertEquals("", TagUid.fromBytes(ByteArray(0)))
    }

    @Test
    fun `冒号短横线与小写统一归一化`() {
        assertEquals("04A1B2C3", TagUid.normalize("04:a1:b2:c3"))
        assertEquals("04A1B2C3", TagUid.normalize(" 04-a1 b2 c3 "))
        assertEquals("04A1B2C3", TagUid.normalize("04A1B2C3"))
    }

    @Test
    fun `空白输入归一化为null`() {
        assertNull(TagUid.normalize(null))
        assertNull(TagUid.normalize("   "))
        assertNull(TagUid.normalize("::--"))
    }

    @Test
    fun `合法UID校验：长度偶数且在8到20之间`() {
        assertTrue(TagUid.isValid("04A1B2C3"))
        assertTrue(TagUid.isValid("04A1B2C3D4E5F6"))
        assertFalse(TagUid.isValid("04A1B2C"))
        assertFalse(TagUid.isValid("04A1B2C3D"))
        assertFalse(TagUid.isValid("04A1B2CG"))
        assertFalse(TagUid.isValid(null))
    }
}
