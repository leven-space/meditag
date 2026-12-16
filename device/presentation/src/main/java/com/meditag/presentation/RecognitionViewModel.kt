package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.GetMedicineForRecognition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 loadByNfc。 */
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
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 读标签 ID → 实时请求云端查详情+过期判断；失败明确提示，不静默排队。 */
    fun loadByNfc(medicineId: String) {
        if (medicineId.isBlank()) {
            _uiState.value = UiState(error = "标签未写入药名，请重新录入")
            return
        }
        _uiState.value = UiState(loading = true)
        viewModelScope.launch {
            _uiState.value = try {
                val result = getMedicineForRecognition(medicineId)
                UiState(
                    medicineName = result.medicine.name,
                    expiryDate = result.medicine.expiryDate,
                    status = result.status,
                )
            } catch (e: MedicineRepositoryException) {
                UiState(error = e.message ?: "网络异常，请重试")
            } catch (e: Exception) {
                UiState(error = "网络异常，请重试")
            }
        }
    }

    fun retry(medicineId: String) = loadByNfc(medicineId)
}
