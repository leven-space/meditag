package com.meditag.data.repository

import com.meditag.data.ai.ChatMessage
import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.domain.ai.AssistantPrompt
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.AssistantExchange
import com.meditag.domain.model.AssistantPageContext
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.AssistantRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式全局语音助手问答：与识别/说明书共用设备直连 OpenAI 兼容通道，纯文本多轮对话。
 *
 * 系统提示词带当前页面/焦点药品/说明书要点/药箱库存与安全边界；历史只带最近 4 轮，避免上下文膨胀；
 * 回答不落盘、不缓存，失败统一抛 [AiRecognitionException] 由助手面板展示可读提示。
 */
@Singleton
class DirectAssistantRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
) : AssistantRepository {

    override suspend fun answer(
        question: String,
        context: AssistantPageContext,
        history: List<AssistantExchange>,
        onDelta: (String) -> Unit,
    ): String {
        val settings = requireConfigured()
        val messages = buildList {
            add(ChatMessage("system", AssistantPrompt.system(context)))
            history.takeLast(MAX_HISTORY_TURNS).forEach { exchange ->
                add(ChatMessage("user", exchange.question))
                add(ChatMessage("assistant", exchange.answer))
            }
            add(ChatMessage("user", AssistantPrompt.user(question)))
        }
        val content = try {
            chatClient.completeChatStream(settings, messages, onDelta = onDelta)
        } catch (e: CancellationException) {
            throw e
        }
        return content.trim().ifEmpty { throw AiRecognitionException("AI 没有给出回答，请再问一次") }
    }

    private fun requireConfigured(): AiSettings = settingsRepository.requireConfigured()

    private companion object {
        /** 只带最近 4 轮问答历史：足够追问上下文，又不会让老人等待太久。 */
        const val MAX_HISTORY_TURNS = 4
    }
}
