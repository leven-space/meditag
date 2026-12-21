package com.meditag.presentation.speech

import com.meditag.domain.capture.FrameIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 播报文案目录守门：
 * 1. 预渲染清单必须恰好 15 句且互不重复（与 device/scripts/prerender_voice_guidance.py 的 PHRASES 一致）；
 * 2. 关键句子的标点/措辞被测试锁定——改文案会先在这里失败，提醒同步脚本并重渲染音频。
 */
class GuidanceSpeechTest {

    @Test
    fun `prerendered catalog has 15 unique lines`() {
        val lines = GuidanceSpeech.prerenderedLines()

        assertEquals(15, lines.size)
        assertEquals("播报文案不得重复（manifest 以文案为键）", lines.size, lines.toSet().size)
        assertEquals(6 + 3 + 6, lines.size)
    }

    @Test
    fun `key video guidance lines keep exact wording expected by manifest`() {
        assertEquals("请把药盒正面朝上，放进框里，拿稳，停 3 秒", GuidanceSpeech.VIDEO_INTRO)
        assertEquals("现在把药盒慢慢向右转一圈，不要着急", GuidanceSpeech.VIDEO_ROTATE)
        assertEquals("继续慢慢转，让每个面都对着镜头", GuidanceSpeech.VIDEO_ROTATE_HALFWAY)
        assertEquals("请把药盒翻到背面，停 3 秒", GuidanceSpeech.VIDEO_BACK_HOLD)
        assertEquals("录好了，正在帮您识别，请稍等", GuidanceSpeech.VIDEO_FINISHED)
        assertEquals("视频读取失败，请重新录一次", GuidanceSpeech.VIDEO_EMPTY)
        assertEquals("这里有点暗，请移到亮一点的地方", GuidanceSpeech.issue(FrameIssue.TOO_DARK))
        assertEquals("信息已经填好，请核对药名和有效期", GuidanceSpeech.CANDIDATE_READY)
    }

    @Test
    fun `all frame issues have distinct hints`() {
        val issueHints = FrameIssue.entries.map { GuidanceSpeech.issue(it) }
        assertEquals(FrameIssue.entries.size, issueHints.toSet().size)
        assertTrue(issueHints.none { it.isBlank() })
    }

    @Test
    fun `every prerendered line has a bundled audio clip in voice manifest`() {
        val candidates = listOf(
            File("../app/src/main/assets/voice/manifest.json"),
            File("app/src/main/assets/voice/manifest.json"),
            File("../device/app/src/main/assets/voice/manifest.json"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: error("找不到 voice manifest：${candidates.map { it.absolutePath }}")
        val text = manifest.readText(Charsets.UTF_8)

        val missing = GuidanceSpeech.prerenderedLines().filter { !text.contains("\"$it\"") }
        assertTrue("manifest 缺少文案（请同步脚本 PHRASES 并重跑预渲染）：$missing", missing.isEmpty())

        val files = Regex("\"([a-z0-9_]+\\.m4a)\"").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(GuidanceSpeech.prerenderedLines().size, files.size)
        files.forEach { name ->
            assertTrue("manifest 指向的音频不存在：$name", File(manifest.parentFile, name).isFile)
        }
    }
}
