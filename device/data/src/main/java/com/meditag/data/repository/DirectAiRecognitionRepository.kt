package com.meditag.data.repository

import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.ai.RecognitionPrompt
import com.meditag.domain.ai.RecognitionResponseParser
import com.meditag.domain.ai.RecognitionParseException
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.AiSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式 AI 识别实现：设备直接调多模态大模型（不经过后台）。
 *
 * 照片路径：先用 ZXing 在端侧从各面照片里解码条码/追溯码（可信包装码数据），
 * 连同逐面标注的提示词 v3 一起发给模型；解析逐字段候选后，若存在端侧解码码则以其为准补全 traceCode。
 * 条码路径：仅把包装码文本交给模型（无照片），traceCode 原样回填用户/扫码得到的码。
 */
@Singleton
class DirectAiRecognitionRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
    private val barcodeScanner: BarcodeScanner,
) : AiRecognitionRepository {

    override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate {
        if (photos.isEmpty()) throw AiRecognitionException("请先拍摄药盒照片")
        val settings = requireConfigured()
        val decodedCodes = decodeCodes(photos)
        val prompt = RecognitionPrompt.build(
            faces = photos.map { it.face.label },
            codes = decodedCodes,
            today = LocalDate.now(),
        )
        val content = try {
            chatClient.complete(settings, photos.map { it.bytes }, prompt)
        } catch (e: CancellationException) {
            throw e
        }
        val candidate = parseOrThrow(content)
        if (candidate.name.isNullOrBlank() && candidate.productionDate.isNullOrBlank() &&
            candidate.expiryDate.isNullOrBlank() && candidate.traceCode.isNullOrBlank()
        ) {
            throw AiRecognitionException("没有识别出药品信息，请重拍清晰照片或手动填写")
        }
        val hardwareCode = decodedCodes.firstOrNull()
        return if (hardwareCode != null) {
            candidate.copy(traceCode = hardwareCode, traceCodeConfidence = 1f)
        } else {
            candidate
        }
    }

    override suspend fun recognizeByCode(code: String): MedicineCandidate {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) throw AiRecognitionException("未读取到条码，请重试")
        val settings = requireConfigured()
        val prompt = RecognitionPrompt.build(codes = listOf(trimmed), today = LocalDate.now())
        val content = try {
            chatClient.complete(settings, emptyList(), prompt)
        } catch (e: CancellationException) {
            throw e
        }
        // 条码模式即使模型给不出药名，也把码本身作为候选保留（可在表单里继续手动填写）
        val candidate = parseOrThrow(content)
        return candidate.copy(traceCode = trimmed, traceCodeConfidence = 1f)
    }

    private fun requireConfigured(): AiSettings {
        val settings = settingsRepository.load()
        if (!settings.isConfigured) throw AiRecognitionException("请先在设置里填写 AI 密钥")
        if (settings.chatEndpoint() == null) throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        return settings
    }

    /** 端侧条码解码：任一张照片解出即用，失败（无码/解码异常）返回空列表，不影响 AI 识别主流程。 */
    private suspend fun decodeCodes(photos: List<MedicinePhoto>): List<String> =
        withContext(Dispatchers.Default) {
            photos.mapNotNull { photo ->
                runCatching { barcodeScanner.decode(photo.bytes) }
                    .getOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.distinct()
        }

    private fun parseOrThrow(content: String): MedicineCandidate = try {
        RecognitionResponseParser.parse(content)
    } catch (e: RecognitionParseException) {
        throw AiRecognitionException("AI 返回内容异常，请重试", e)
    }
}
