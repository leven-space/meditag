package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.config.ServerConfigRepository
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.usecase.PairDevice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 设备配对状态机（UDF）：老人只输入一次 6 位数字，之后免登录。 */
@HiltViewModel
class PairingViewModel @Inject constructor(
    private val pairDevice: PairDevice,
    private val serverConfig: ServerConfigRepository,
) : ViewModel() {

    data class UiState(
        val code: String = "",
        val pairing: Boolean = false,
        val error: String? = null,
        val paired: Boolean = false,
        val serverUrl: String = "",
        val serverUrlDraft: String = "",
        val editingServer: Boolean = false,
        val serverError: String? = null,
        val serverSaved: Boolean = false,
    )

    private val _uiState = MutableStateFlow(
        UiState(serverUrl = serverConfig.baseUrl(), serverUrlDraft = serverConfig.baseUrl()),
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 只保留数字，最多 6 位，避免老人误输入字母。 */
    fun onCodeChange(value: String) {
        _uiState.value = _uiState.value.copy(
            code = value.filter(Char::isDigit).take(6),
            error = null,
        )
    }

    /** 每次进入配对页时重置（保留后台地址），避免上次 success 状态把用户直接带回首页。 */
    fun reset() {
        val url = serverConfig.baseUrl()
        _uiState.value = UiState(serverUrl = url, serverUrlDraft = url)
    }

    fun pair(model: String) {
        val state = _uiState.value
        if (state.code.length != 6) {
            _uiState.value = state.copy(error = "请输入家人给您的 6 位数字")
            return
        }
        _uiState.value = state.copy(pairing = true, error = null)
        viewModelScope.launch {
            _uiState.value = try {
                pairDevice(code = state.code, deviceName = "安心药盒", model = model)
                _uiState.value.copy(pairing = false, paired = true)
            } catch (e: DeviceNotBoundException) {
                _uiState.value.copy(pairing = false, error = e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value.copy(pairing = false, error = "网络异常，请重试")
            }
        }
    }

    fun openServerSettings() {
        _uiState.value = _uiState.value.copy(
            editingServer = true,
            serverUrlDraft = _uiState.value.serverUrl,
            serverError = null,
            serverSaved = false,
        )
    }

    fun dismissServerSettings() {
        _uiState.value = _uiState.value.copy(editingServer = false, serverError = null)
    }

    fun onServerUrlChange(value: String) {
        _uiState.value = _uiState.value.copy(serverUrlDraft = value, serverError = null)
    }

    /** 保存后台地址；非法地址留在弹窗内提示，合法则立即生效。 */
    fun saveServerUrl() {
        val saved = serverConfig.save(_uiState.value.serverUrlDraft)
        _uiState.value = if (saved == null) {
            _uiState.value.copy(serverError = "请输入 http(s)://IP:端口，例如 http://192.168.1.10:8080")
        } else {
            _uiState.value.copy(
                serverUrl = saved,
                serverUrlDraft = saved,
                editingServer = false,
                serverError = null,
                serverSaved = true,
            )
        }
    }
}
