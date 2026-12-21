package com.meditag.data.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AI 配置本机加密存储：API Key 走 EncryptedSharedPreferences（Android Keystore 主密钥 AES-256-GCM），
 * 只保存在设备上，不上报、不写日志。接口地址与模型名一并存放，便于切换兼容服务。
 */
@Singleton
class AiSettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AiSettingsRepository {

    private val prefs: SharedPreferences by lazy {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            FILE_NAME,
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /**
     * 进程内缓存：识别/说明书/问答/ASR/TTS 每次调用都会 load()，
     * 避免反复走 Keystore 解密与读盘；保存时同步更新缓存。
     */
    @Volatile
    private var cached: AiSettings? = null

    override fun load(): AiSettings {
        cached?.let { return it }
        val loaded = readFromPrefs()
        cached = loaded
        return loaded
    }

    private fun readFromPrefs(): AiSettings {
        val defaults = AiSettings()
        val storedModel = prefs.getString(KEY_MODEL, defaults.model) ?: defaults.model
        val stored = AiSettings(
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
            baseUrl = prefs.getString(KEY_BASE_URL, defaults.baseUrl) ?: defaults.baseUrl,
            // 历史默认模型自动迁移到旗舰多模态 qwen4-max（用户自选的其它模型不动）
            model = if (storedModel in AiSettings.LEGACY_DEFAULT_MODELS) defaults.model else storedModel,
            temperature = prefs.getFloat(KEY_TEMPERATURE, defaults.temperature),
            // 旧默认（1200/2000）在 Qwen4 思考模式下必然截断，历史配置自动迁移到新默认
            maxTokens = prefs.getInt(KEY_MAX_TOKENS, defaults.maxTokens)
                .let { if (it in AiSettings.LEGACY_SMALL_MAX_TOKENS) defaults.maxTokens else it },
            enableThinking = prefs.getBoolean(KEY_ENABLE_THINKING, defaults.enableThinking),
        )
        val safe = stored.copy(
            temperature = AiSettings.sanitizeTemperature(stored.temperature),
            maxTokens = AiSettings.sanitizeMaxTokens(stored.maxTokens),
        )
        // 历史/损坏的地址回退默认，避免把非法 URL 带给请求层
        return if (AiSettings.normalizeBaseUrl(safe.baseUrl) == null) {
            safe.copy(baseUrl = defaults.baseUrl)
        } else {
            safe
        }
    }

    override fun save(settings: AiSettings): AiSettings {
        val normalized = settings.trimmed()
        prefs.edit()
            .putString(KEY_API_KEY, normalized.apiKey)
            .putString(KEY_BASE_URL, normalized.baseUrl)
            .putString(KEY_MODEL, normalized.model)
            .putFloat(KEY_TEMPERATURE, normalized.temperature)
            .putInt(KEY_MAX_TOKENS, normalized.maxTokens)
            .putBoolean(KEY_ENABLE_THINKING, normalized.enableThinking)
            .apply()
        cached = normalized
        return normalized
    }

    private companion object {
        const val FILE_NAME = "meditag_ai_secure"
        const val KEY_API_KEY = "ai_api_key"
        const val KEY_BASE_URL = "ai_base_url"
        const val KEY_MODEL = "ai_model"
        const val KEY_TEMPERATURE = "ai_temperature"
        const val KEY_MAX_TOKENS = "ai_max_tokens"
        const val KEY_ENABLE_THINKING = "ai_enable_thinking"
    }
}
