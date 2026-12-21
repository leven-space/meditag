package com.meditag.data.repository

import com.meditag.data.ai.ChatMessage
import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.domain.ai.MedicineQaPrompt
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.MedicineQaRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式药品知识问答：与识别/说明书共用设备直连 OpenAI 兼容通道，纯文本多轮对话。
 *
 * 系统提示词带识别药品信息 + 说明书要点 + 安全边界；历史只带最近 4 轮，避免上下文膨胀；
 * 回答不落盘、不缓存，失败统一抛 [AiRecognitionException] 由结果页提示并语音播报。
 */
@Singleton
class DirectMedicineQaRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
) : MedicineQaRepository {

    override suspend fun answer(
        question: String,
        context: MedicineQaContext,
        history: List<MedicineQaExchange>,
        onDelta: (String) -> Unit,
    ): String {
        val settings = requireConfigured()
        val messages = buildList {
            add(ChatMessage("system", MedicineQaPrompt.system(context)))
            history.takeLast(MAX_HISTORY_TURNS).forEach { exchange ->
                add(ChatMessage("user", exchange.question))
                add(ChatMessage("assistant", exchange.answer))
            }
            add(ChatMessage("user", MedicineQaPrompt.user(question)))
        }
        val content = try {
            chatClient.completeChatStream(settings, messages, onDelta = onDelta)
        } catch (e: CancellationException) {
            throw e
        }
        return content.trim().ifEmpty { throw AiRecognitionException("AI 没有给出回答，请再问一次") }
    }

    private fun requireConfigured(): AiSettings {
        val settings = settingsRepository.load()
        if (!settings.isConfigured) throw AiRecognitionException("请先在设置里填写 AI 密钥")
        if (settings.chatEndpoint() == null) throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        return settings
    }

    private companion object {
        /** 只带最近 4 轮问答历史：足够追问上下文，又不会让老人等待太久。 */
        const val MAX_HISTORY_TURNS = 4
    }
}
