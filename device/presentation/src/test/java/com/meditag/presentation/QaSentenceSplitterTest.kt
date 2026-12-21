package com.meditag.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QaSentenceSplitterTest {

    @Test
    fun `splits on sentence ending punctuation across deltas`() {
        val splitter = QaSentenceSplitter()

        assertEquals(emptyList<String>(), splitter.append("每天一次，"))
        assertEquals(listOf("每天一次，每次一片。"), splitter.append("每次一片。"))
        assertNull(splitter.flush())
    }

    @Test
    fun `multiple sentences in one delta are all returned in order`() {
        val splitter = QaSentenceSplitter()

        val sentences = splitter.append("饭前服用！不要空腹？有什么不舒服；请咨询医生。")

        assertEquals(
            listOf("饭前服用！", "不要空腹？", "有什么不舒服；", "请咨询医生。"),
            sentences,
        )
        assertNull(splitter.flush())
    }

    @Test
    fun `flush returns remaining text without sentence ending`() {
        val splitter = QaSentenceSplitter()
        assertEquals(emptyList<String>(), splitter.append("对本品过敏者禁用"))

        assertEquals("对本品过敏者禁用", splitter.flush())
        assertNull("flush 后缓冲清空", splitter.flush())
    }

    @Test
    fun `long text without punctuation is cut at max chars to start tts early`() {
        val splitter = QaSentenceSplitter(maxChars = 10)

        val sentences = splitter.append("一二三四五六七八九十甲乙丙")

        assertEquals(listOf("一二三四五六七八九十"), sentences)
        assertEquals("甲乙丙", splitter.flush())
    }

    @Test
    fun `newline counts as sentence boundary`() {
        val splitter = QaSentenceSplitter()

        assertEquals(listOf("第一行", "第二行。"), splitter.append("第一行\n第二行。"))
    }
}
