package com.meditag.data.repository

import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.domain.ai.DrugInstructionParser
import com.meditag.domain.ai.DrugInstructionPrompt
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.DrugInfoRepository
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式药品说明书要点查询：与识别共用同一条「设备直连 OpenAI 兼容模型」通道，只发文本不发图片。
 *
 * 数据源如实标注为 `ai_generated`（模型整理，非官方说明书）；不落盘、不缓存、不排队，
 * 失败一律抛 [AiRecognitionException] 由上层提示重试。后续接入权威药品库只需替换本实现。
 */
@Singleton
class DirectDrugInfoRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
) : DrugInfoRepository {

    override suspend fun lookup(name: String?, code: String?): DrugInstruction? {
        val settings = requireConfigured()
        val prompt = DrugInstructionPrompt.build(name = name, code = code, today = LocalDate.now())
        val content = try {
            chatClient.complete(settings, emptyList(), prompt)
        } catch (e: CancellationException) {
            throw e
        }
        return DrugInstructionParser.parse(content)
    }

    private fun requireConfigured(): AiSettings {
        val settings = settingsRepository.load()
        if (!settings.isConfigured) throw AiRecognitionException("请先在设置里填写 AI 密钥")
        if (settings.chatEndpoint() == null) throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        return settings
    }
}
