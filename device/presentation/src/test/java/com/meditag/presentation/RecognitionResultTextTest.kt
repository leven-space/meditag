package com.meditag.presentation

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 识别结果页纯逻辑守门测试：
 * 1. 字段 → 证据帧（AI 标注）映射与越界丢弃；
 * 2. 视频关键帧/相册照片的来源说明与横幅；
 * 3. 语音播报摘要包含药名、口语化日期与依据关键帧数量。
 */
class RecognitionResultTextTest {

    private val videoFrames = listOf(
        EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1), label = "正面停留", capturedAtMs = 6_200L),
        EntryViewModel.CapturedPhoto(MedicineFace.BACK, byteArrayOf(2), label = "背面停留", capturedAtMs = 21_200L),
    )

    @Test
    fun `fields map evidence frames to video captions and drop out of range indexes`() {
        val candidate = MedicineCandidate(
            name = "阿托伐他汀钙片",
            nameFrame = 1,
            productionDateFrame = 1,
            expiryDateFrame = 2,
            traceCodeFrame = 9,
        )

        val fields = RecognitionResultText.fields(
            name = "阿托伐他汀钙片",
            productionDate = "",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
            candidate = candidate,
            frames = videoFrames,
        )

        val name = fields.first { it.key == "name" }
        assertEquals("第 1 帧 · 正面停留 · 6.2 秒", name.frameCaption)
        assertEquals("AI 标注：来自第 1 帧 · 正面停留 · 6.2 秒", RecognitionResultText.sourceNote(name, videoFrames))

        val production = fields.first { it.key == "productionDate" }
        assertNull("未识别字段不标注来源", production.frameIndex)
        assertNull(RecognitionResultText.sourceNote(production, videoFrames))

        val expiry = fields.first { it.key == "expiryDate" }
        assertEquals("第 2 帧 · 背面停留 · 21.2 秒", expiry.frameCaption)

        val trace = fields.first { it.key == "traceCode" }
        assertNull("越界证据帧丢弃", trace.frameIndex)
        assertEquals("没有具体证据帧时说明为综合判断", "AI 标注：根据视频关键帧综合判断", RecognitionResultText.sourceNote(trace, videoFrames))

        assertEquals(setOf(1, 2), RecognitionResultText.referencedFrameIndexes(fields))
    }

    @Test
    fun `gallery photos use photo captions instead of video frames`() {
        val photos = listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1)))
        val candidate = MedicineCandidate(name = "布洛芬", nameFrame = 1)
        val fields = RecognitionResultText.fields("布洛芬", "", "", null, candidate, photos)
        val name = fields.first { it.key == "name" }

        assertEquals("第 1 张照片", name.frameCaption)
        assertEquals("AI 标注：来自第 1 张照片", RecognitionResultText.sourceNote(name, photos))

        val expiry = fields.first { it.key == "expiryDate" }
        assertNull(expiry.frameCaption)
        assertEquals("AI 标注：根据识别照片综合判断", RecognitionResultText.sourceNote(expiry.copy(value = "2027-03"), photos))
    }

    @Test
    fun `annotation banner names the video key frames`() {
        assertEquals(
            "AI 已根据这段视频的 2 个关键帧标注，关键信息已加粗",
            RecognitionResultText.annotationBanner(videoFrames),
        )
        assertEquals(
            "AI 已根据 1 张识别照片标注，关键信息已加粗",
            RecognitionResultText.annotationBanner(listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1)))),
        )
        assertEquals("AI 已标注识别信息，关键信息已加粗", RecognitionResultText.annotationBanner(emptyList()))
    }

    @Test
    fun `spoken summary reads key info with video source and spoken dates`() {
        val summary = RecognitionResultText.spokenSummary(
            name = "阿托伐他汀钙片",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            frames = videoFrames,
        )

        assertEquals(
            "识别完成。根据视频 2 个关键帧，药名：阿托伐他汀钙片，生产日期 2025 年 3 月，有效期到 2027 年 3 月。请核对关键信息。",
            summary,
        )
    }

    @Test
    fun `spoken summary handles photos and missing fields honestly`() {
        val photos = listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1)))
        assertEquals(
            "识别完成。根据 1 张照片，药名：布洛芬。请核对关键信息。",
            RecognitionResultText.spokenSummary("布洛芬", "", "", photos),
        )
        assertEquals(
            "识别完成。根据视频 2 个关键帧，请核对药品信息。",
            RecognitionResultText.spokenSummary("", "", "", videoFrames),
        )
    }

    @Test
    fun `speakable date formats year month and leaves invalid text untouched`() {
        assertEquals("2027 年 3 月", RecognitionResultText.speakableDate("2027-03"))
        assertEquals("2025 年 12 月", RecognitionResultText.speakableDate("2025-12-31"))
        assertEquals("24个月", RecognitionResultText.speakableDate("24个月"))
        assertTrue(RecognitionResultText.isVideoFrames(videoFrames))
        assertTrue(!RecognitionResultText.isVideoFrames(listOf(EntryViewModel.CapturedPhoto(MedicineFace.FRONT, byteArrayOf(1)))))
    }
}
