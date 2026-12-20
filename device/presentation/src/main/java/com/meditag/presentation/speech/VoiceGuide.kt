package com.meditag.presentation.speech

/**
 * 语音播报/引导端口（presentation 只依赖接口，系统 TextToSpeech 实现在 app 层注入）。
 * 单机模式下取景引导与碰一碰播报都走系统 TTS，不依赖后台与网络合成。
 * 播报失败不应影响取景、拍照与识别结果展示，实现方自行吞掉异常。
 */
interface VoiceGuide {
    /**
     * 播报一句；[interrupt] 为 true 时打断上一句（默认），false 时排队。
     * [onDone] 在该句播报完成或失败时回调（主线程），用于收起「正在朗读」状态。
     */
    fun speak(text: String, interrupt: Boolean = true, onDone: (() -> Unit)? = null)

    /** 立即停止播报（取消采集 / 重新识别 / 离开页面）。 */
    fun stop()
}
