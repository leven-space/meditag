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

    override fun load(): AiSettings {
        val defaults = AiSettings()
        val stored = AiSettings(
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
            baseUrl = prefs.getString(KEY_BASE_URL, defaults.baseUrl) ?: defaults.baseUrl,
            model = prefs.getString(KEY_MODEL, defaults.model) ?: defaults.model,
        )
        // 历史/损坏的地址回退默认，避免把非法 URL 带给请求层
        return if (AiSettings.normalizeBaseUrl(stored.baseUrl) == null) {
            stored.copy(baseUrl = defaults.baseUrl)
        } else {
            stored
        }
    }

    override fun save(settings: AiSettings): AiSettings {
        val normalized = settings.trimmed()
        prefs.edit()
            .putString(KEY_API_KEY, normalized.apiKey)
            .putString(KEY_BASE_URL, normalized.baseUrl)
            .putString(KEY_MODEL, normalized.model)
            .apply()
        return normalized
    }

    private companion object {
        const val FILE_NAME = "meditag_ai_secure"
        const val KEY_API_KEY = "ai_api_key"
        const val KEY_BASE_URL = "ai_base_url"
        const val KEY_MODEL = "ai_model"
    }
}
