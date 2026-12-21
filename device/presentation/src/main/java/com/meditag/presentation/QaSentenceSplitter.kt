package com.meditag.presentation

/**
 * 把大模型流式增量切成适合送入 TTS 的句子：
 * 遇到句末标点（。！？!?；;\n）立即切句，首句更早开始合成；
 * 没有标点但超过 [maxChars] 时也强制切分，避免整段回答长时间没有声音。
 */
class QaSentenceSplitter(private val maxChars: Int = DEFAULT_MAX_CHARS) {

    private val buffer = StringBuilder()

    /** 追加一段增量，返回本次可切出的完整句子列表（已去除首尾空白）。 */
    fun append(delta: String): List<String> {
        if (delta.isEmpty()) return emptyList()
        buffer.append(delta)
        val sentences = mutableListOf<String>()
        while (true) {
            val boundary = findBoundary()
            if (boundary < 0) break
            val sentence = buffer.substring(0, boundary + 1).trim()
            buffer.delete(0, boundary + 1)
            if (sentence.isNotEmpty()) sentences += sentence
        }
        return sentences
    }

    /** 流结束时取出剩余文本；没有剩余返回 null。 */
    fun flush(): String? {
        val rest = buffer.toString().trim()
        buffer.setLength(0)
        return rest.ifEmpty { null }
    }

    /** 返回切分点下标（包含该字符）；没有可切分点返回 -1。 */
    private fun findBoundary(): Int {
        if (buffer.isEmpty()) return -1
        val limit = minOf(buffer.length, maxChars)
        for (index in 0 until limit) {
            if (buffer[index] in SENTENCE_ENDS) return index
        }
        return if (buffer.length >= maxChars) maxChars - 1 else -1
    }

    companion object {
        const val DEFAULT_MAX_CHARS = 60
        private val SENTENCE_ENDS = setOf('。', '！', '？', '!', '?', '；', ';', '\n')
    }
}
