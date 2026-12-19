package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.DeviceIdentity
import com.meditag.domain.model.RecognitionMode
import com.meditag.domain.model.RecognitionReport
import com.meditag.domain.model.TagUid
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.RecognitionResult
import com.meditag.domain.usecase.ResolveByUid
import com.meditag.domain.usecase.ReportRecognition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * 一碰两自动分流状态机（UDF + 不可变 State，原型 v2 交互范式）：
 * 读到已建档 UID → 播报药名/效期/板序号；读到空白/未建档标签 → 自动转建档；
 * 网络失败 → 大字提示重试（不排队补报、不缓存离线数据）。
 * 播报成功后按契约 §3.8 上报一条 `nfc` 识别记录，上报失败只在副行提示并给重试。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val resolveByUid: ResolveByUid,
    private val reportRecognition: ReportRecognition,
    private val deviceIdentity: DeviceIdentity,
) : ViewModel() {

    /** 识别记录上报状态：只影响副行提示，不影响「这是什么药」的播报。 */
    enum class ReportState { SENDING, SENT, FAILED }

    sealed interface TapState {
        /** 待碰页：全屏提示「把药贴上来」。 */
        data object Idle : TapState

        data class Resolving(val uid: String) : TapState

        /** 已建档：播报同一药名/效期 + 这块是第几板；[uid] 为该次碰到的标签编号。 */
        data class Found(
            val result: RecognitionResult,
            val uid: String,
            val reportState: ReportState = ReportState.SENDING,
        ) : TapState

        /** 未建档：自动进入建档流程，并带上这张标签的 UID。 */
        data class NeedRegister(val uid: String, val reason: String) : TapState

        data class Failed(val message: String, val uid: String?) : TapState
    }

    private val _uiState = MutableStateFlow<TapState>(TapState.Idle)
    val uiState: StateFlow<TapState> = _uiState.asStateFlow()

    private var lastUid: String? = null

    /** 待上报 / 上报失败的识别记录，供「重试上报」原样重发。 */
    private var lastReport: RecognitionReport? = null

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
            try {
                val result = resolveByUid(normalized)
                val found = TapState.Found(result, normalized)
                _uiState.value = found
                sendReport(found)
            } catch (e: MedicineRepositoryException) {
                _uiState.value = if (e.kind == FailureKind.NOT_FOUND) {
                    TapState.NeedRegister(normalized, e.message ?: "这个标签还没建档")
                } else {
                    TapState.Failed(e.message ?: "网络异常，请重试", normalized)
                }
            } catch (e: Exception) {
                _uiState.value = TapState.Failed("网络异常，请重试", normalized)
            }
        }
    }

    /** 大字「再试一次」：重放上一次 UID。 */
    fun retry() {
        lastUid?.let(::onTagTapped)
    }

    /** 副行「重试上报」：只重发识别记录，不重新识别，避免重复播报。 */
    fun retryReport() {
        val report = lastReport ?: return
        val found = _uiState.value as? TapState.Found ?: return
        if (found.reportState == ReportState.SENDING) return
        viewModelScope.launch { send(report, found) }
    }

    /** 回到待碰页（换一盒药 / 取消建档）。 */
    fun resetToIdle() {
        _uiState.value = TapState.Idle
    }

    /** 播报后实时上报一条 `nfc` 识别记录（契约 §3.8），失败只在副行提示可重试。 */
    private suspend fun sendReport(found: TapState.Found) {
        val report = reportOf(found).also { lastReport = it }
        send(report, found)
    }

    private suspend fun send(report: RecognitionReport, found: TapState.Found) {
        _uiState.value = found.copy(reportState = ReportState.SENDING)
        try {
            reportRecognition(report)
            updateReportState(found.result, ReportState.SENT)
        } catch (_: Exception) {
            updateReportState(found.result, ReportState.FAILED)
        }
    }

    private fun updateReportState(result: RecognitionResult, state: ReportState) {
        val current = _uiState.value as? TapState.Found ?: return
        if (current.result != result) return
        _uiState.value = current.copy(reportState = state)
    }

    private fun reportOf(found: TapState.Found): RecognitionReport = RecognitionReport(
        id = UUID.randomUUID().toString(),
        medicineId = found.result.medicine.id,
        packId = found.result.pack.id,
        nfcUid = found.uid,
        recognitionMode = RecognitionMode.NFC,
        confidence = null,
        resultStatus = found.result.status,
        deviceId = deviceIdentity.value,
        timestampEpoch = System.currentTimeMillis() / 1000,
    )
}
