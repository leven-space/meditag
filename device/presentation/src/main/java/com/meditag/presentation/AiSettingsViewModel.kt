package com.meditag.presentation

import androidx.lifecycle.ViewModel
import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * AI 识别设置状态机（UDF）：设备端直连大模型的密钥/接口地址/模型名编辑与校验。
 * 校验失败留在弹窗内给出大字原因；保存后写入本机加密存储，首页未配置提示随之消失。
 */
@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    private val repository: AiSettingsRepository,
) : ViewModel() {

    data class UiState(
        val editing: Boolean = false,
        /** 是否已填写密钥（首页据此显示未配置提示）。 */
        val configured: Boolean = false,
        val apiKey: String = "",
        val baseUrl: String = "",
        val model: String = "",
        val error: String? = null,
    )

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private fun initialState(): UiState {
        val saved = repository.load()
        return UiState(
            configured = saved.isConfigured,
            apiKey = saved.apiKey,
            baseUrl = saved.baseUrl,
            model = saved.model,
        )
    }

    fun open() {
        val saved = repository.load()
        _uiState.value = UiState(
            editing = true,
            configured = saved.isConfigured,
            apiKey = saved.apiKey,
            baseUrl = saved.baseUrl,
            model = saved.model,
            error = null,
        )
    }

    fun dismiss() {
        _uiState.value = _uiState.value.copy(editing = false, error = null)
    }

    fun onApiKeyChange(value: String) {
        _uiState.value = _uiState.value.copy(apiKey = value, error = null)
    }

    fun onBaseUrlChange(value: String) {
        _uiState.value = _uiState.value.copy(baseUrl = value, error = null)
    }

    fun onModelChange(value: String) {
        _uiState.value = _uiState.value.copy(model = value, error = null)
    }

    /** 校验并保存：密钥必填、地址必须为 http(s)、模型名必填；非法时留在弹窗内提示。 */
    fun save() {
        val state = _uiState.value
        val apiKey = state.apiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.value = state.copy(error = "请填写 AI 密钥（API Key）")
            return
        }
        val baseUrl = AiSettings.normalizeBaseUrl(state.baseUrl)
        if (baseUrl == null) {
            _uiState.value = state.copy(
                error = "接口地址需以 https:// 或 http:// 开头，例如 https://dashscope.aliyuncs.com/compatible-mode/v1",
            )
            return
        }
        val model = state.model.trim()
        if (model.isEmpty()) {
            _uiState.value = state.copy(error = "请填写模型名称，例如 qwen-vl-max")
            return
        }
        val saved = repository.save(AiSettings(apiKey = apiKey, baseUrl = baseUrl, model = model))
        _uiState.value = UiState(
            editing = false,
            configured = saved.isConfigured,
            apiKey = saved.apiKey,
            baseUrl = saved.baseUrl,
            model = saved.model,
            error = null,
        )
    }
}
