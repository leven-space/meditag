package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.Medicine
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.RegisterMedicine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
) : ViewModel() {

    data class UiState(
        val name: String = "",
        val nameFromAi: Boolean = false,
        val productionDate: String = "",
        val expiryDate: String = "",
        val saving: Boolean = false,
        val savedMedicine: Medicine? = null,
        val error: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    fun onNameChange(value: String) = update { copy(name = value, nameFromAi = false, error = null) }
    fun onProductionDateChange(value: String) = update { copy(productionDate = value, error = null) }
    fun onExpiryDateChange(value: String) = update { copy(expiryDate = value, error = null) }

    /** AI/扫码候选只做预填，仍须人工点「确认入库」才算落库。 */
    fun applyCandidate(candidate: MedicineCandidate) = update {
        copy(
            name = candidate.name.orEmpty(),
            nameFromAi = !candidate.name.isNullOrBlank(),
            productionDate = candidate.productionDate.orEmpty(),
            expiryDate = candidate.expiryDate.orEmpty(),
            error = null,
        )
    }

    /** 人工确认入库：调用领域用例上报云端。 */
    fun confirmAndSave() {
        val s = _uiState.value
        if (s.name.isBlank()) {
            update { copy(error = "药品名称不能为空，请重新录入") }
            return
        }
        _uiState.value = s.copy(saving = true, error = null)
        viewModelScope.launch {
            _uiState.value = try {
                val saved = registerMedicine(
                    candidate = MedicineCandidate(),
                    confirmedName = s.name,
                    confirmedProductionDate = s.productionDate.ifBlank { null },
                    confirmedExpiryDate = s.expiryDate.ifBlank { null },
                )
                _uiState.value.copy(saving = false, savedMedicine = saved)
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(saving = false, error = e.message ?: "网络异常，请重试")
            } catch (e: Exception) {
                _uiState.value.copy(saving = false, error = "网络异常，请重试")
            }
        }
    }

    fun clearSaved() = update { copy(savedMedicine = null) }

    private fun update(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block()
    }
}
