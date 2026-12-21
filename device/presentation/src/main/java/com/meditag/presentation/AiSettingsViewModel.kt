package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.AiConnectionTest
import com.meditag.domain.model.AiModelInfo
import com.meditag.domain.repository.AiDiagnosticsException
import com.meditag.domain.repository.AiDiagnosticsRepository
import com.meditag.domain.repository.AiSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AI 识别设置状态机（UDF）：设备端直连大模型的密钥/地址/模型/生成参数编辑与校验，
 * 并负责「获取模型（DashScope 原生优先、OpenAI 兼容兜底）」与「测试连接」两个诊断动作。
 * 测试与拉取模型均使用当前草稿（无需先保存）；校验/诊断结果统一在 [UiState.error] / [UiState.testResult] 呈现。
 */
@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    private val repository: AiSettingsRepository,
    private val diagnostics: AiDiagnosticsRepository,
) : ViewModel() {

    data class UiState(
        val editing: Boolean = false,
        /** 是否已填写密钥（首页据此显示未配置提示）。 */
        val configured: Boolean = false,
        val apiKey: String = "",
        val baseUrl: String = "",
        val model: String = "",
        /** 温度/最大输出以文本草稿编辑，保存前解析与范围校验。 */
        val temperature: String = DEFAULT_TEMPERATURE_DRAFT,
        val maxTokens: String = DEFAULT_MAX_TOKENS_DRAFT,
        /** 深度思考开关：默认开启（与 qwen4-max 官方默认一致）。 */
        val enableThinking: Boolean = true,
        val error: String? = null,
        val models: List<AiModelInfo> = emptyList(),
        val loadingModels: Boolean = false,
        val modelsError: String? = null,
        val testing: Boolean = false,
        val testResult: AiConnectionTest? = null,
    ) {
        /** 当前模型输入框对应的已选模型信息（用于展示上下文/最大输出/是否支持图像）。 */
        val selectedModelInfo: AiModelInfo?
            get() = models.firstOrNull { it.id == model.trim() }
    }

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private fun initialState(): UiState {
        val saved = repository.load()
        return fromSettings(saved)
    }

    private fun fromSettings(saved: AiSettings, editing: Boolean = false): UiState = UiState(
        editing = editing,
        configured = saved.isConfigured,
        apiKey = saved.apiKey,
        baseUrl = saved.baseUrl,
        model = saved.model,
        temperature = formatTemperature(saved.temperature),
        maxTokens = saved.maxTokens.toString(),
        enableThinking = saved.enableThinking,
    )

    fun open() {
        _uiState.value = fromSettings(repository.load(), editing = true)
    }

    fun dismiss() {
        _uiState.value = _uiState.value.copy(
            editing = false,
            error = null,
            testing = false,
            loadingModels = false,
        )
    }

    fun onApiKeyChange(value: String) {
        // 密钥/地址变更后旧模型列表与测试结果不再可信
        _uiState.value = _uiState.value.copy(
            apiKey = value,
            error = null,
            models = emptyList(),
            modelsError = null,
            testResult = null,
        )
    }

    fun onBaseUrlChange(value: String) {
        _uiState.value = _uiState.value.copy(
            baseUrl = value,
            error = null,
            models = emptyList(),
            modelsError = null,
            testResult = null,
        )
    }

    fun onModelChange(value: String) {
        _uiState.value = _uiState.value.copy(model = value, error = null, testResult = null)
    }

    fun onTemperatureChange(value: String) {
        _uiState.value = _uiState.value.copy(temperature = value, error = null)
    }

    fun onMaxTokensChange(value: String) {
        _uiState.value = _uiState.value.copy(maxTokens = value, error = null)
    }

    /** 切换深度思考：Qwen4 下会把思维链预算一起写进请求，故旧测试结果不再可信。 */
    fun onThinkingToggle(value: Boolean) {
        _uiState.value = _uiState.value.copy(enableThinking = value, error = null, testResult = null)
    }

    /** 点选模型列表中的某一项：回填模型 ID 并清除旧测试结果。 */
    fun selectModel(modelId: String) {
        _uiState.value = _uiState.value.copy(model = modelId, error = null, testResult = null)
    }

    /** 拉取可用模型列表（支持图像的排前面），展示 ID 与上下文/输出参数。 */
    fun fetchModels() {
        val state = _uiState.value
        if (state.loadingModels) return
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
        _uiState.value = state.copy(loadingModels = true, modelsError = null, error = null)
        viewModelScope.launch {
            try {
                val models = diagnostics.listModels(
                    AiSettings(
                        apiKey = apiKey,
                        baseUrl = baseUrl,
                        model = state.model.trim(),
                        enableThinking = state.enableThinking,
                    ),
                )
                _uiState.value = _uiState.value.copy(
                    models = models,
                    loadingModels = false,
                    modelsError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiDiagnosticsException) {
                _uiState.value = _uiState.value.copy(
                    loadingModels = false,
                    modelsError = e.message ?: "获取模型列表失败，请重试",
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(loadingModels = false, modelsError = "获取模型列表失败，请重试")
            }
        }
    }

    /** 连通性测试：用当前草稿配置发一条最小请求，返回成功/失败、耗时与模型回复。 */
    fun testConnection() {
        val state = _uiState.value
        if (state.testing) return
        val draft = validateDraft(state, requireModel = true) ?: return
        _uiState.value = state.copy(testing = true, testResult = null, error = null)
        viewModelScope.launch {
            try {
                val result = diagnostics.testConnection(draft)
                _uiState.value = _uiState.value.copy(testing = false, testResult = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    testing = false,
                    testResult = AiConnectionTest(false, 0L, draft.model, null, "测试失败，请重试"),
                )
            }
        }
    }

    /** 校验并保存：密钥/地址/模型必填，温度 0–2，最大输出 1–262144；非法时留在弹窗内提示。 */
    fun save() {
        val state = _uiState.value
        if (state.loadingModels || state.testing) {
            _uiState.value = state.copy(error = if (state.testing) "请等待连接测试完成" else "请等待模型列表获取完成")
            return
        }
        val draft = validateDraft(state, requireModel = true) ?: return
        val saved = repository.save(draft)
        _uiState.value = fromSettings(saved, editing = false)
    }

    /**
     * 校验草稿并组装 [AiSettings]；不合法时把原因写入 [UiState.error] 并返回 null。
     * 校验顺序：密钥 → 地址 → 模型（按需）→ 温度 → 最大输出。
     */
    private fun validateDraft(state: UiState, requireModel: Boolean): AiSettings? {
        val apiKey = state.apiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.value = state.copy(error = "请填写 AI 密钥（API Key）")
            return null
        }
        val baseUrl = AiSettings.normalizeBaseUrl(state.baseUrl)
        if (baseUrl == null) {
            _uiState.value = state.copy(
                error = "接口地址需以 https:// 或 http:// 开头，例如 https://dashscope.aliyuncs.com/compatible-mode/v1",
            )
            return null
        }
        val model = state.model.trim()
        if (requireModel && model.isEmpty()) {
            _uiState.value = state.copy(error = "请填写模型名称，例如 qwen4-max")
            return null
        }
        val temperature = state.temperature.trim().toFloatOrNull()
        if (temperature == null || !temperature.isFinite() ||
            temperature < AiSettings.MIN_TEMPERATURE || temperature > AiSettings.MAX_TEMPERATURE
        ) {
            _uiState.value = state.copy(error = "温度需为 0 到 2 之间的数字，例如 0")
            return null
        }
        val maxTokens = state.maxTokens.trim().toIntOrNull()
        if (maxTokens == null || maxTokens < AiSettings.MIN_MAX_TOKENS || maxTokens > AiSettings.MAX_MAX_TOKENS) {
            _uiState.value = state.copy(error = "最大输出需为 1 到 262144 之间的整数，例如 32768")
            return null
        }
        return AiSettings(
            apiKey = apiKey,
            baseUrl = baseUrl,
            model = model,
            temperature = temperature,
            maxTokens = maxTokens,
            enableThinking = state.enableThinking,
        )
    }

    private companion object {
        const val DEFAULT_TEMPERATURE_DRAFT = "0"
        const val DEFAULT_MAX_TOKENS_DRAFT = "32768"

        fun formatTemperature(value: Float): String =
            if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()
    }
}
