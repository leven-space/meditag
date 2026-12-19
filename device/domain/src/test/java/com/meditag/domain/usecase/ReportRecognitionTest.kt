package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.RecognitionMode
import com.meditag.domain.model.RecognitionReport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ReportRecognitionTest {

    private fun report(
        mode: RecognitionMode = RecognitionMode.NFC,
        uid: String? = "04:a1:b2:c3",
        confidence: Double? = null,
    ) = RecognitionReport(
        id = "r1",
        medicineId = "m-1",
        packId = "p2",
        nfcUid = uid,
        recognitionMode = mode,
        confidence = confidence,
        resultStatus = ExpiryStatus.VALID,
        deviceId = "note14pro-01",
    )

    @Test
    fun `碰一碰上报前归一化标签UID`() = runBlocking {
        val repo = FakeMedicineRepository()

        ReportRecognition(repo)(report())

        assertEquals("04A1B2C3", repo.reportedLogs.single().nfcUid)
        assertEquals(RecognitionMode.NFC, repo.reportedLogs.single().recognitionMode)
        assertNull(repo.reportedLogs.single().confidence)
    }

    @Test
    fun `视觉置信度越界钳到0到1之间`() = runBlocking {
        val repo = FakeMedicineRepository()

        ReportRecognition(repo)(report(mode = RecognitionMode.VISION, uid = null, confidence = 1.8))

        assertEquals(1.0, repo.reportedLogs.single().confidence ?: -1.0, 0.0001)
        assertNull(repo.reportedLogs.single().nfcUid)
    }

    @Test
    fun `兜底通道没有置信度也不带标签`() = runBlocking {
        val repo = FakeMedicineRepository()

        ReportRecognition(repo)(report(mode = RecognitionMode.FALLBACK, uid = null))

        assertEquals(RecognitionMode.FALLBACK, repo.reportedLogs.single().recognitionMode)
        assertNull(repo.reportedLogs.single().confidence)
    }

    @Test
    fun `碰一碰缺标签编号拒绝上报`() = runBlocking {
        val repo = FakeMedicineRepository()

        try {
            ReportRecognition(repo)(report(uid = null))
            fail("应抛异常")
        } catch (_: IllegalArgumentException) {
            assertEquals(0, repo.reportedLogs.size)
        }
    }

    @Test
    fun `缺设备标识拒绝上报`() = runBlocking {
        val repo = FakeMedicineRepository()
        val broken = report().copy(deviceId = " ")

        try {
            ReportRecognition(repo)(broken)
            fail("应抛异常")
        } catch (_: IllegalArgumentException) {
            assertEquals(0, repo.reportedLogs.size)
        }
    }
}
