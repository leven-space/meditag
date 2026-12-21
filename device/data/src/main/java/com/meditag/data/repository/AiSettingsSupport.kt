package com.meditag.data.repository

import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiSettingsRepository

/** 直连模型前统一校验配置：未填密钥或接口地址非法时给出面向老人的可读提示。 */
internal fun AiSettingsRepository.requireConfigured(): AiSettings {
    val settings = load()
    if (!settings.isConfigured) throw AiRecognitionException("请先在设置里填写 AI 密钥")
    if (settings.chatEndpoint() == null) throw AiRecognitionException("AI 接口地址不正确，请到设置里检查")
    return settings
}
