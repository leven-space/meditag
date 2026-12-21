package com.meditag.presentation.speech

/**
 * 流式语音合成（TTS）端口：识别结果页问答使用；presentation 只依赖接口，
 * app 层用 DashScope 实时语音合成（WebSocket 文本流 + PCM 音频流）实现。
 *
 * 典型用法：LLM 流式增量按句切分后逐句 [append]，全部送完后 [finish]；
 * 回调在主线程；[cancel] 立即停止播放并丢弃后续音频，不再回调。
 */
interface StreamingSpeechSynthesizer {
    /** 开始一次合成会话；[onDone] 在全部音频播放完毕时回调，[onError] 给可读错误文案。 */
    fun start(onDone: () -> Unit, onError: (String) -> Unit)

    /** 追加一句待合成文本；首句之前可多次调用，实现方按顺序排队。 */
    fun append(text: String)

    /** 所有文本已送完，请求收尾；实现方在音频播放完毕后回调 onDone。 */
    fun finish()

    /** 取消当前会话：停止播放、关闭连接并丢弃后续回调。 */
    fun cancel()
}
