package com.meditag.presentation.speech

/**
 * 语音引导端口（presentation 只依赖接口，系统 TextToSpeech 实现在 app 层注入）。
 * 引导语音是即时反馈能力：播报失败不应影响取景与拍照，实现方自行吞掉异常。
 */
interface VoiceGuide {
    /** 播报一句引导；[interrupt] 为 true 时打断上一句（默认），false 时排队。 */
    fun speak(text: String, interrupt: Boolean = true)

    /** 立即停止播报（取消采集 / 离开页面）。 */
    fun stop()
}
