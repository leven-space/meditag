package com.meditag.presentation.speech

/**
 * 语音输入（ASR）端口：识别结果页语音提问使用；presentation 只依赖接口，
 * app 层用 DashScope 实时语音识别（WebSocket + 麦克风 PCM 流）实现（权限由页面先申请）。
 * 回调在主线程；失败给老人可读文案；[stop] 取消本次收音且不再回调。
 */
interface SpeechInput {
    /**
     * 开始一次收音（半双工，服务端 VAD 自动断句）：
     * [onPartial] 实时转写预览（如「您说：…」），[onResult] 最终转写（空串表示没听清），
     * [onError] 可读错误文案。
     */
    fun start(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
    )

    fun stop()
}
