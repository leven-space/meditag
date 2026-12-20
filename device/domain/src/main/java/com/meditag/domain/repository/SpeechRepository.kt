package com.meditag.domain.repository

/**
 * 语音播报仓储（纯领域端口）：把播报文本实时交给云端合成，拿回音频字节。
 * 云端优先，不做本地缓存；失败抛 [SpeechUnavailableException]，播报失败不影响识别结果展示。
 */
interface SpeechRepository {
    suspend fun synthesize(text: String): ByteArray
}

/** 语音合成不可用（网络异常/服务端未配置 Key/上游失败）。播报属增强能力，上层降级为提示重试。 */
class SpeechUnavailableException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
