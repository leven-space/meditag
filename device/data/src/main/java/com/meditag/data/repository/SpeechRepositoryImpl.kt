package com.meditag.data.repository

import com.meditag.data.remote.SpeechApi
import com.meditag.domain.repository.SpeechRepository
import com.meditag.domain.repository.SpeechUnavailableException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import javax.inject.Inject

/**
 * 云端语音合成实现：文本 → 后台 DashScope 代理 → 音频字节。
 * 不缓存音频、不落盘复用；失败统一包装为 [SpeechUnavailableException]，由界面降级提示。
 * 走长耗时 AI client，避免合成超过普通请求的读超时。
 */
class SpeechRepositoryImpl @Inject constructor(
    private val api: SpeechApi,
) : SpeechRepository {

    override suspend fun synthesize(text: String): ByteArray = try {
        api.speech(text).use { it.bytes() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw SpeechUnavailableException("网络异常，语音播报暂不可用", e)
    } catch (e: Exception) {
        throw SpeechUnavailableException("语音播报暂不可用，请重试", e)
    }
}
