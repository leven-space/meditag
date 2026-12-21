package com.meditag.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TraceCodeDetectorTest {

    @Test
    fun `finds 20 digit drug trace code inside OCR text`() {
        val text = "药品追溯码\n8123 4567 8901 2345 6789\n请用支付宝扫码"

        assertEquals("81234567890123456789", TraceCodeDetector.findInText(text))
    }

    @Test
    fun `tolerates hyphens and ignores shorter numbers`() {
        val text = "批准文号 国药准字Z1234 条码 6901234567890 追溯码 8123456789-0123456789"

        assertEquals("81234567890123456789", TraceCodeDetector.findInText(text))
    }

    @Test
    fun `does not treat a 21 digit run as a trace code`() {
        assertNull(TraceCodeDetector.findInText("序列 812345678901234567890"))
    }

    @Test
    fun `accepts GS1 application identifier syntax`() {
        val text = "(01)06901234567892(17)270301(10)B2401"

        val found = TraceCodeDetector.findInText(text)
        assertEquals("(01)06901234567892(17)270301(10)B2401", found)
        assertTrue(TraceCodeDetector.isTraceCode(found!!))
    }

    @Test
    fun `classifies plain EAN13 as product code and 20 digits as trace code`() {
        val product = TraceCodeDetector.classify("6901234567890", "EAN_13")
        val trace = TraceCodeDetector.classify("81234567890123456789", "CODE_128")
        val qr = TraceCodeDetector.classify("https://example.com/m/abc", "QR_CODE")

        assertEquals(BarcodeKind.PRODUCT_CODE, product.kind)
        assertEquals(BarcodeKind.TRACE_CODE, trace.kind)
        assertEquals(BarcodeKind.OTHER, qr.kind)
        assertFalse(TraceCodeDetector.isTraceCode("6901234567890"))
    }
}
