package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.GetMedicineForRecognition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 loadByTagUid。 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val getMedicineForRecognition: GetMedicineForRecognition,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val medicineName: String? = null,
        val expiryDate: String? = null,
        val status: ExpiryStatus = ExpiryStatus.UNKNOWN,
        val error: String? = null,
        /** 设备令牌失效：引导用户回到配对页重新绑定。 */
        val needsPairing: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 读标签 UID → 实时请求云端解析（uid → pack → medicine）；失败明确提示，不静默排队。 */
    fun loadByTagUid(tagUid: String) {
        if (tagUid.isBlank()) {
            _uiState.value = UiState(error = "标签里没有 UID，请重新录入并写入标签")
            return
        }
        _uiState.value = UiState(loading = true)
        viewModelScope.launch {
            _uiState.value = try {
                val result = getMedicineForRecognition(tagUid)
                UiState(
                    medicineName = result.medicine.name,
                    expiryDate = result.medicine.expiryDate,
                    status = result.status,
                )
            } catch (e: DeviceNotBoundException) {
                UiState(error = e.message ?: "设备未绑定，请让家人重新绑定", needsPairing = true)
            } catch (e: MedicineRepositoryException) {
                UiState(error = e.message ?: "网络异常，请重试")
            } catch (e: Exception) {
                UiState(error = "网络异常，请重试")
            }
        }
    }

    fun retry(tagUid: String) = loadByTagUid(tagUid)

    /** 重新配对成功后清除引导标记。 */
    fun clearPairingRequired() {
        _uiState.value = _uiState.value.copy(needsPairing = false, error = null)
    }
}
