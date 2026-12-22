package com.meditag.presentation.assistant

/** 助手对话气泡：fromUser=true 为用户语音转写，false 为助手流式回答。 */
data class AssistantMessage(
    val fromUser: Boolean,
    val text: String,
)

/** 助手会话阶段（面板据此切换状态文案与主按钮行为）。 */
enum class AssistantPhase {
    /** 面板关闭/会话未开启。 */
    OFF,

    /** 正在收音（服务端 VAD 自动断句）。 */
    LISTENING,

    /** 已提交问题，等待/接收模型首字。 */
    THINKING,

    /** 助手回答正在流式播报。 */
    SPEAKING,

    /** 出错或连续没听清，等待用户点按恢复。 */
    PAUSED,
}

/**
 * 全局助手不可变状态（UDF）：
 * [active] 表示用户已打开助手（期望会话存活）；[messages] 仅保留最近 [MAX_MESSAGES] 条用于界面展示，
 * 模型多轮历史由 Controller 从消息配对取最近 4 轮。
 */
data class AssistantUiState(
    val active: Boolean = false,
    val phase: AssistantPhase = AssistantPhase.OFF,
    val messages: List<AssistantMessage> = emptyList(),
    val partial: String = "",
    val error: String? = null,
    /** 上下文指示文案，如「识别结果页 · 布洛芬缓释胶囊」。 */
    val contextLabel: String = "",
) {
    companion object {
        /** 界面最多保留的气泡数（约 10 轮），更早的仅不展示，避免长时间会话状态膨胀。 */
        const val MAX_MESSAGES = 20
    }
}
