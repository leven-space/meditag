package com.meditag.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.meditag.domain.config.GeneralSettings
import com.meditag.domain.repository.GeneralSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 通用设置本机存储：提醒开关/时刻与语音语速/音色。
 * 均为非敏感偏好（AI Key 仍在 [com.meditag.data.ai.AiSettingsStore] 加密存储），
 * 使用普通 SharedPreferences；读取时统一过 [GeneralSettings.sanitized] 兜底损坏值。
 */
@Singleton
class GeneralSettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) : GeneralSettingsRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cached: GeneralSettings? = null

    override fun load(): GeneralSettings {
        cached?.let { return it }
        val defaults = GeneralSettings()
        val stored = GeneralSettings(
            reminderEnabled = prefs.getBoolean(KEY_REMINDER_ENABLED, defaults.reminderEnabled),
            reminderHour = prefs.getInt(KEY_REMINDER_HOUR, defaults.reminderHour),
            reminderMinute = prefs.getInt(KEY_REMINDER_MINUTE, defaults.reminderMinute),
            speechRate = prefs.getFloat(KEY_SPEECH_RATE, defaults.speechRate),
            voiceId = prefs.getString(KEY_VOICE_ID, defaults.voiceId) ?: defaults.voiceId,
        ).sanitized()
        cached = stored
        return stored
    }

    override fun save(settings: GeneralSettings): GeneralSettings {
        val normalized = settings.sanitized()
        prefs.edit()
            .putBoolean(KEY_REMINDER_ENABLED, normalized.reminderEnabled)
            .putInt(KEY_REMINDER_HOUR, normalized.reminderHour)
            .putInt(KEY_REMINDER_MINUTE, normalized.reminderMinute)
            .putFloat(KEY_SPEECH_RATE, normalized.speechRate)
            .putString(KEY_VOICE_ID, normalized.voiceId)
            .apply()
        cached = normalized
        return normalized
    }

    private companion object {
        const val FILE_NAME = "meditag_general_settings"
        const val KEY_REMINDER_ENABLED = "reminder_enabled"
        const val KEY_REMINDER_HOUR = "reminder_hour"
        const val KEY_REMINDER_MINUTE = "reminder_minute"
        const val KEY_SPEECH_RATE = "speech_rate"
        const val KEY_VOICE_ID = "tts_voice_id"
    }
}
