package com.meditag.domain.repository

import com.meditag.domain.config.GeneralSettings

/**
 * 通用本机设置仓储（纯领域端口）：提醒时刻/开关、语音语速/音色。
 * 实现位于 data 层（普通 SharedPreferences，非敏感配置无需加密）。
 */
interface GeneralSettingsRepository {
    /** 读取设置；从未保存或值损坏时返回归一化默认值。 */
    fun load(): GeneralSettings

    /** 归一化并保存，返回实际落盘的设置。 */
    fun save(settings: GeneralSettings): GeneralSettings
}
