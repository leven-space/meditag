package com.meditag.data.config

import android.content.Context
import com.meditag.data.remote.ApiConfig
import com.meditag.domain.config.ServerAddress
import com.meditag.domain.config.ServerConfigRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 后台地址存普通 SharedPreferences：不是密钥，允许家属在配对页修改。 */
@Singleton
class ServerConfigStore @Inject constructor(
    @ApplicationContext context: Context,
) : ServerConfigRepository {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun baseUrl(): String =
        prefs.getString(KEY_BASE_URL, null) ?: ApiConfig.DEFAULT_BASE_URL

    override fun save(baseUrl: String): String? {
        val normalized = ServerAddress.normalize(baseUrl) ?: return null
        prefs.edit().putString(KEY_BASE_URL, normalized).apply()
        return normalized
    }

    private companion object {
        const val FILE_NAME = "meditag_settings"
        const val KEY_BASE_URL = "server_base_url"
    }
}
