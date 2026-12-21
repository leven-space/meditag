package com.meditag.data.repository

import android.util.Log
import com.meditag.data.ai.OpenAiCompatibleChatClient
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.ai.OpenAiDiagnostics
import com.meditag.domain.ai.RecognitionPrompt
import com.meditag.domain.ai.RecognitionResponseParser
import com.meditag.domain.ai.RecognitionParseException
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.DrugInfoRepository
import com.meditag.domain.usecase.LookupDrugByCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单机模式 AI 识别实现：设备直接调多模态大模型（不经过后台）。
 *
 * 图片路径（视频抽帧为主、相册照片兼容）：先用 ZXing 在端侧从各帧里解码条码/追溯码（可信包装码数据），
 * 连同逐帧标注的提示词 v5 一起发给模型（视频帧会带时间戳与「360° 旋转」说明，并要求逐字段给出证据帧序号）；
 * 解析逐字段候选后，若存在端侧解码码则以其为准补全 traceCode（同时清掉模型给的 traceCodeFrame）。
 * 条码路径：不再只把码文本丢给「字段抽取」提示词（码里根本没有药名，必然返回全空候选），
 * 改走 [LookupDrugByCode]：端侧解析 GS1 码内日期 + 实时查药品信息给出药名，traceCode 原样回填。
 */
@Singleton
class DirectAiRecognitionRepository @Inject constructor(
    private val chatClient: OpenAiCompatibleChatClient,
    private val settingsRepository: AiSettingsRepository,
    private val barcodeScanner: BarcodeScanner,
    private val drugInfoRepository: DrugInfoRepository,
) : AiRecognitionRepository {

    override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate {
        if (photos.isEmpty()) throw AiRecognitionException("请先录制药盒视频或选择照片")
        val settings = requireConfigured()
        val decodedCodes = decodeCodes(photos)
        val fromVideo = photos.any { it.label != null || it.capturedAtMs != null }
        val prompt = RecognitionPrompt.build(
            faces = photos.map(::frameLabel),
            codes = decodedCodes,
            today = LocalDate.now(),
            fromVideo = fromVideo,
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
            // 端侧扫码得到的码本身可信：来源记为端侧扫码，不再标注为某帧识别
            candidate.copy(traceCode = hardwareCode, traceCodeConfidence = 1f, traceCodeFrame = null)
        } else {
            candidate
        }
    }

    override suspend fun recognizeByCode(code: String): MedicineCandidate =
        LookupDrugByCode(drugInfoRepository)(code).candidate

    /** 视频抽帧标签：优先用帧语义标签，并附上视频内时间（秒），方便模型理解时间顺序。 */
    private fun frameLabel(photo: MedicinePhoto): String {
        val base = photo.label ?: photo.face.label
        val atMs = photo.capturedAtMs ?: return base
        return "%s（视频第 %.1f 秒）".format(Locale.US, base, atMs / 1000.0)
    }

    private fun requireConfigured(): AiSettings {
        val settings = settingsRepository.load()
        if (!settings.isConfigured) throw AiRecognitionException("请先在设置里填写 AI 密钥")
        if (settings.chatEndpoint() == null) throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
        return settings
    }

    /** 端侧条码解码：追溯码优先于商品条码，失败（无码/解码异常）返回空列表，不影响 AI 识别主流程。 */
    private suspend fun decodeCodes(photos: List<MedicinePhoto>): List<String> =
        withContext(Dispatchers.Default) {
            photos.mapNotNull { photo ->
                runCatching { barcodeScanner.decodeDetailed(photo.bytes) }.getOrNull()
            }
                .sortedBy { if (it.kind == BarcodeKind.TRACE_CODE) 0 else 1 }
                .map { it.text }
                .distinct()
        }

    private fun parseOrThrow(content: String): MedicineCandidate = try {
        RecognitionResponseParser.parse(content)
    } catch (e: RecognitionParseException) {
        Log.w(TAG, "AI content not a JSON object: ${OpenAiDiagnostics.sanitize(content).take(200)}")
        throw AiRecognitionException("AI 返回内容异常，请重试", e)
    }

    private companion object {
        const val TAG = "MeditagAi"
    }
}
