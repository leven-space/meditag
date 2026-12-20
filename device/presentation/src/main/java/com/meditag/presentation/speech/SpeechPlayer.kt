package com.meditag.presentation.speech

/**
 * 语音播放端口：presentation 只依赖接口，具体播放器（MediaPlayer）在 app 层实现并由 Hilt 注入。
 * 播放失败不应阻断识别结果展示，因此实现方自行吞掉播放异常。
 */
interface SpeechPlayer {
    /** 播放一段音频（会打断上一段）。 */
    suspend fun play(audio: ByteArray)

    /** 立即停止当前播放，用于重新识别或离页。 */
    fun stop()
}
