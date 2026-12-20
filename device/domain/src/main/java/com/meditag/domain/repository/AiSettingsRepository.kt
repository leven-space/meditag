package com.meditag.domain.repository

import com.meditag.domain.config.AiSettings

/**
 * 设备端 AI 配置仓储（纯领域端口）：读写在 data 层用加密存储实现。
 * 单机模式下模型密钥只保存在本机，不经过后台。
 */
interface AiSettingsRepository {
    /** 读取本机配置；从未保存过时返回默认配置（未配置密钥）。 */
    fun load(): AiSettings

    /** 规范化并保存，返回实际保存后的配置。 */
    fun save(settings: AiSettings): AiSettings
}
