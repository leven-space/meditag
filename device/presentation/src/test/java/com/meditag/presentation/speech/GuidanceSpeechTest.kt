package com.meditag.presentation.speech

import com.meditag.domain.capture.FrameIssue
import com.meditag.domain.model.MedicineFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 播报文案目录守门：
 * 1. 预渲染清单必须恰好 29 句且互不重复（与 device/scripts/prerender_voice_guidance.py 的 PHRASES 一致）；
 * 2. 关键句子的标点/措辞被测试锁定——改文案会先在这里失败，提醒同步脚本并重渲染音频。
 */
class GuidanceSpeechTest {

    @Test
    fun `prerendered catalog has 29 unique lines`() {
        val lines = GuidanceSpeech.prerenderedLines()

        assertEquals(29, lines.size)
        assertEquals("播报文案不得重复（manifest 以文案为键）", lines.size, lines.toSet().size)
        assertEquals(7 + 6 + 5 + 6 + 5, lines.size)
    }

    @Test
    fun `key guidance lines keep exact wording expected by manifest`() {
        assertEquals("请把药盒的正面放进框里，拿稳一点，会自动拍照", GuidanceSpeech.FRONT_INTRO)
        assertEquals("第 1 面拍好了，请翻到背面，放进框里", GuidanceSpeech.capturedTo(1, MedicineFace.BACK))
        assertEquals("第 5 面拍好了，请翻到底面，放进框里", GuidanceSpeech.capturedTo(5, MedicineFace.BOTTOM))
        assertEquals("请把药盒的底面放进框里，会自动拍照", GuidanceSpeech.promptFor(MedicineFace.BOTTOM))
        assertEquals("这里有点暗，请移到亮一点的地方", GuidanceSpeech.issue(FrameIssue.TOO_DARK))
        assertEquals(
            "这一面和刚才拍的第 1 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』",
            GuidanceSpeech.duplicate(MedicineFace.FRONT),
        )
        assertEquals("6 面都拍好了，正在帮您识别，请稍等", GuidanceSpeech.FINISHED_ALL)
        assertEquals("信息已经填好，请核对药名和有效期", GuidanceSpeech.CANDIDATE_READY)
    }

    @Test
    fun `all frame issues have distinct hints and all faces have prompts`() {
        val issueHints = FrameIssue.entries.map { GuidanceSpeech.issue(it) }
        assertEquals(FrameIssue.entries.size, issueHints.toSet().size)
        assertTrue(issueHints.none { it.isBlank() })

        val prompts = MedicineFace.entries.map { GuidanceSpeech.promptFor(it) }
        assertEquals(MedicineFace.entries.size, prompts.toSet().size)
        assertEquals("请把药盒的正面放进框里，会自动拍照", prompts.first())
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
