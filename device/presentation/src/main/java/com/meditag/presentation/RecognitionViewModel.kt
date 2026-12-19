package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.RecognitionResult
import com.meditag.domain.usecase.ResolveByUid
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 一碰两自动分流状态机（UDF + 不可变 State，原型 v2 交互范式）：
 * 读到已建档 UID → 播报药名/效期/板序号；读到空白/未建档标签 → 自动转建档；
 * 网络失败 → 大字提示重试（不排队补报、不缓存离线数据）。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val resolveByUid: ResolveByUid,
) : ViewModel() {

    sealed interface TapState {
        /** 待碰页：全屏提示「把药贴上来」。 */
        data object Idle : TapState

        data class Resolving(val uid: String) : TapState

        /** 已建档：播报同一药名/效期 + 这块是第几板。 */
        data class Found(val result: RecognitionResult) : TapState

        /** 未建档：自动进入建档流程，并带上这张标签的 UID。 */
        data class NeedRegister(val uid: String, val reason: String) : TapState

        data class Failed(val message: String, val uid: String?) : TapState
    }

    private val _uiState = MutableStateFlow<TapState>(TapState.Idle)
    val uiState: StateFlow<TapState> = _uiState.asStateFlow()

    private var lastUid: String? = null

    /** 碰一碰入口：前台 dispatcher 读到硬件 UID 后零点击触发。 */
    fun onTagTapped(uid: String) {
        val normalized = TagUid.normalize(uid)
        if (normalized == null) {
            _uiState.value = TapState.Failed("没读到标签，请重新贴一下", null)
            return
        }
        lastUid = normalized
        _uiState.value = TapState.Resolving(normalized)
        viewModelScope.launch {
            _uiState.value = try {
                TapState.Found(resolveByUid(normalized))
            } catch (e: MedicineRepositoryException) {
                if (e.kind == FailureKind.NOT_FOUND) {
                    TapState.NeedRegister(normalized, e.message ?: "这个标签还没建档")
                } else {
                    TapState.Failed(e.message ?: "网络异常，请重试", normalized)
                }
            } catch (e: Exception) {
                TapState.Failed("网络异常，请重试", normalized)
            }
        }
    }

    /** 大字「再试一次」：重放上一次 UID。 */
    fun retry() {
        lastUid?.let(::onTagTapped)
    }

    /** 回到待碰页（换一盒药 / 取消建档）。 */
    fun resetToIdle() {
        _uiState.value = TapState.Idle
    }
}
