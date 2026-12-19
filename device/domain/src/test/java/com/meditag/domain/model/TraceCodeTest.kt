package com.meditag.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TraceCodeTest {

    @Test
    fun `普通一维码原样清洗后作为追溯码`() {
        assertEquals("6901234567890", TraceCode.fromScan(" 6901234567890 "))
    }

    @Test
    fun `GS1的DataMatrix取01后面的GTIN`() {
        val raw = "]d2" + "01" + "06901234567890" + "17" + "270331" + "\u001D" + "21ABC123"

        assertEquals("06901234567890", TraceCode.fromScan(raw))
    }

    @Test
    fun `GS分隔符与括号被清洗掉并转大写`() {
        assertEquals("ABC123", TraceCode.clean("(abc)123\u001D"))
    }

    @Test
    fun `空白码返回null由页面提示重扫`() {
        assertNull(TraceCode.fromScan("   "))
        assertNull(TraceCode.fromScan(null))
    }

    @Test
    fun `过短的误扫不当作追溯码`() {
        assertNull(TraceCode.fromScan("123"))
    }
}
