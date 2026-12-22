package com.meditag.presentation.speech

/**
 * 短时语音引导/确认播报端口（presentation 只依赖接口，系统 TextToSpeech 实现在 app 层注入）。
 *
 * 全局语音助手重构后，本端口仅保留两类用途：
 * 1. 视频采集过程中的阶段指令、取景纠正与「重听」（手眼忙碌场景的任务引导，走预渲染音频 + 系统 TTS 兜底）；
 * 2. 助手命中确定性语音导航后的一句固定确认语。
 *
 * 旧的碰一碰自动播报、识别结果摘要念稿、问答错误播报均已移除，问答答案统一走
 * [StreamingSpeechSynthesizer]。播报失败不应影响取景、拍照、识别与页面展示，实现方自行吞掉异常。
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
