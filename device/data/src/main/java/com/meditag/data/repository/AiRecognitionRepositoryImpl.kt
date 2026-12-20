package com.meditag.data.repository

import com.meditag.data.remote.AiRecognitionDto
import com.meditag.data.remote.MeditagApi
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.DeviceNotBoundException
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named

/**
 * 云端 AI 识别仓储实现：实时调 /ai/recognize，失败按语义包装为领域异常。
 * 401 表示设备令牌失效（引导重新配对）；503 无 Key / 429 限流 → 提示重试；网络异常 → 提示重试。
 * 注入 @Named("ai") 长超时 client：图片上传 + 云端推理可能超过普通 30s 上限。
 */
class AiRecognitionRepositoryImpl @Inject constructor(
    @Named("ai") private val api: MeditagApi,
) : AiRecognitionRepository {

    override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate {
        if (photos.isEmpty()) throw AiRecognitionException("请先拍摄药盒照片")
        val parts = photos.mapIndexed { index, photo ->
            MultipartBody.Part.createFormData(
                "images",
                "photo_$index.jpg",
                photo.bytes.toRequestBody(JPEG_MEDIA_TYPE),
            )
        }
        return call { api.recognize(images = parts, code = null) }
    }

    override suspend fun recognizeByCode(code: String): MedicineCandidate {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) throw AiRecognitionException("未读取到条码，请重试")
        val codePart = trimmed.toRequestBody(TEXT_MEDIA_TYPE)
        return call { api.recognize(images = emptyList(), code = codePart) }
    }

    private suspend fun call(request: suspend () -> AiRecognitionDto): MedicineCandidate = try {
        request().toCandidate()
    } catch (e: HttpException) {
        when (e.code()) {
            401 -> throw DeviceNotBoundException()
            503 -> throw AiRecognitionException("识别服务暂不可用，请手动填写")
            429 -> throw AiRecognitionException("识别次数过多，请稍后重试")
            else -> throw AiRecognitionException("识别失败(${e.code()})，请重试")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw AiRecognitionException("网络异常，请重试")
    } catch (e: AiRecognitionException) {
        throw e
    } catch (e: DeviceNotBoundException) {
        throw e
    } catch (e: Exception) {
        throw AiRecognitionException("识别失败，请重试", e)
    }

    private fun AiRecognitionDto.toCandidate(): MedicineCandidate = MedicineCandidate(
        name = fields["name"]?.value,
        nameConfidence = fields["name"]?.confidence?.toFloat() ?: 0f,
        productionDate = fields["productionDate"]?.value,
        productionDateConfidence = fields["productionDate"]?.confidence?.toFloat() ?: 0f,
        expiryDate = fields["expiryDate"]?.value,
        expiryDateConfidence = fields["expiryDate"]?.confidence?.toFloat() ?: 0f,
        traceCode = fields["traceCode"]?.value,
    )

    private companion object {
        val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
        val TEXT_MEDIA_TYPE = "text/plain".toMediaType()
    }
}
