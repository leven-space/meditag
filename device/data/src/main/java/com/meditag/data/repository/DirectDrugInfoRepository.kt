package com.meditag.data.repository

import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.data.local.LocalInstructionCache
import com.meditag.domain.ai.DrugInstructionParser
import com.meditag.domain.ai.DrugInstructionPrompt
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.DrugInfoRepository
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式药品说明书要点查询：与识别共用同一条「设备直连 OpenAI 兼容模型」通道，只发文本不发图片。
 *
 * 数据源如实标注为 `ai_generated`（模型整理，非官方说明书）；按追溯码/药名做 30 天本机缓存，
 * 命中后不重复请求且离线可读；失败一律抛 [AiRecognitionException] 由上层提示重试。
 * 后续接入权威药品库只需替换本实现。
 */
@Singleton
class DirectDrugInfoRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
    private val instructionCache: LocalInstructionCache,
) : DrugInfoRepository {

    override suspend fun lookup(name: String?, code: String?): DrugInstruction? {
        val cacheKey = LocalInstructionCache.keyOf(name, code)
        if (cacheKey != null) {
            instructionCache.get(cacheKey)?.let { return it }
        }
        val settings = requireConfigured()
        val prompt = DrugInstructionPrompt.build(name = name, code = code, today = LocalDate.now())
        val content = try {
            chatClient.complete(settings, emptyList(), prompt)
        } catch (e: CancellationException) {
            throw e
        }
        val instruction = DrugInstructionParser.parse(content)
        if (cacheKey != null && instruction != null && instruction.hasContent()) {
            instructionCache.put(cacheKey, instruction)
        }
        return instruction
    }

    private fun requireConfigured(): AiSettings = settingsRepository.requireConfigured()
}
