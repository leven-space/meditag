package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.InventoryItem
import com.meditag.domain.usecase.InventorySummary
import com.meditag.domain.usecase.QueryMedicineInventory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 药箱库存页状态机（UDF + 不可变 State）：
 * 进入页面或返回首页时实时读取本地档案，按统一过期口径分类并按紧急程度排序；
 * 支持按状态筛选（全部 / 已过期 / 快到期 / 放心用 / 日期不明）。
 */
@HiltViewModel
class InventoryViewModel @Inject constructor(
    private val queryInventory: QueryMedicineInventory,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val allItems: List<InventoryItem> = emptyList(),
        val visibleItems: List<InventoryItem> = emptyList(),
        val summary: InventorySummary = InventorySummary(),
        /** null 表示「全部」。 */
        val filter: ExpiryStatus? = null,
        val error: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
    }

    /** 重新读取本地档案；已有数据时保持旧列表可见，避免刷新闪烁。 */
    fun refresh() {
        loadJob?.cancel()
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        loadJob = viewModelScope.launch {
            _uiState.value = try {
                val inventory = queryInventory()
                val filter = _uiState.value.filter
                _uiState.value.copy(
                    loading = false,
                    allItems = inventory.items,
                    visibleItems = inventory.filter(filter),
                    summary = inventory.summary,
                    error = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(loading = false, error = e.message ?: "药箱读取失败，请重试")
            } catch (e: Exception) {
                _uiState.value.copy(loading = false, error = "药箱读取失败，请重试")
            }
        }
    }

    fun setFilter(status: ExpiryStatus?) {
        val current = _uiState.value
        _uiState.value = current.copy(
            filter = status,
            visibleItems = if (status == null) {
                current.allItems
            } else {
                current.allItems.filter { it.status == status }
            },
        )
    }
}
