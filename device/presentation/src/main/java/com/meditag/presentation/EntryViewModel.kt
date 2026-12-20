package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。
 *
 * AI 识别流程：单个「AI 识别」入口 → 六面拍照采集（最多 6 张）→ 一次上传全部分析（含条形码面）。
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
    private val bindTag: BindTag,
    private val recognizeMedicine: RecognizeMedicine,
) : ViewModel() {

    companion object {
        /** 药盒六面：最多拍 6 张；其中某面为条形码/追溯码。 */
        const val MAX_CAPTURE_IMAGES = 6
    }

    data class UiState(
        val name: String = "",
        val nameFromAi: Boolean = false,
        /** 保留 AI 候选原值：确认入库时据此标记 source=ai_candidate，而不是写死 manual。 */
        val aiCandidate: MedicineCandidate? = null,
        val productionDate: String = "",
        val expiryDate: String = "",
        val saving: Boolean = false,
        /** AI 识别中：大按钮禁用并显示「正在识别，请稍候」。 */
        val recognizing: Boolean = false,
        /** 六面拍照采集态：true 时展示采集面板（已拍 N / 6 面）。 */
        val captureMode: Boolean = false,
        /** 已拍的压缩后照片（最多 6 张），一次上传给云端分析。 */
        val capturedImages: List<ByteArray> = emptyList(),
        /** 采集提示：已拍 N / 6 面、请继续拍下一面。 */
        val captureHint: String? = null,
        /** 识别完成后的大字提示。 */
        val recognitionHint: String? = null,
        val savedMedicine: Medicine? = null,
        val savedPackId: String? = null,
        /** 等待用户把标签靠近手机写入；为 true 时 NFC 事件走写标签分支。 */
        val awaitingTagWrite: Boolean = false,
        val bindingTag: Boolean = false,
        val tagWriteMessage: String? = null,
        val tagWriteError: String? = null,
        val error: String? = null,
        /** 设备令牌失效：引导用户回到配对页重新绑定。 */
        val needsPairing: Boolean = false,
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
            aiCandidate = candidate,
            productionDate = candidate.productionDate.orEmpty(),
            expiryDate = candidate.expiryDate.orEmpty(),
            error = null,
        )
    }

    /** 进入六面拍照采集：清空上次照片，进入采集态等待逐面拍摄。 */
    fun startCapture() = update {
        copy(
            captureMode = true,
            capturedImages = emptyList(),
            captureHint = "请拍药盒的第 1 面（共 6 面，含条形码那一面）",
            error = null,
            recognitionHint = null,
        )
    }

    /** 拍照回调：追加一张压缩后的照片；最多 6 面，空照片拒绝。 */
    fun addCapturedImage(bytes: ByteArray) {
        val s = _uiState.value
        if (!s.captureMode) return
        if (bytes.isEmpty()) {
            update { copy(captureHint = "照片读取失败，请重拍这一面") }
            return
        }
        if (s.capturedImages.size >= MAX_CAPTURE_IMAGES) {
            update { copy(captureHint = "已拍 6 / 6 面，可以开始识别") }
            return
        }
        val next = s.capturedImages + bytes
        update {
            copy(
                capturedImages = next,
                captureHint = if (next.size == MAX_CAPTURE_IMAGES) {
                    "已拍 6 / 6 面，可以开始识别"
                } else {
                    "已拍 ${next.size} / $MAX_CAPTURE_IMAGES 面，请继续拍第 ${next.size + 1} 面"
                },
                error = null,
            )
        }
    }

    /** 清空重拍：照片清空但留在采集态。 */
    fun clearCapturedImages() = update {
        copy(
            capturedImages = emptyList(),
            captureHint = "请重新拍药盒的第 1 面（共 6 面）",
            error = null,
        )
    }

    /** 取消本次采集：退出采集态并清空照片。 */
    fun cancelCapture() = update {
        copy(
            captureMode = false,
            capturedImages = emptyList(),
            captureHint = null,
            error = null,
        )
    }

    /** 相机权限被拒：大字提示，引导去系统设置授权。 */
    fun onCameraPermissionDenied() = update {
        copy(error = "需要相机权限才能拍照识别，请在系统设置中允许后重试")
    }

    /**
     * 开始识别已拍的六面照片：一次上传全部图片（含条形码面），成功只预填候选，仍须人工确认。
     * 失败大字提示重试，不阻塞手动填写。
     */
    fun recognizeCaptured() {
        val images = _uiState.value.capturedImages
        if (images.isEmpty()) {
            update { copy(error = "请先拍至少 1 面照片") }
            return
        }
        _uiState.value = _uiState.value.copy(recognizing = true, error = null, recognitionHint = null)
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByImage(images)
                applyCandidate(candidate)
                update {
                    copy(
                        recognizing = false,
                        captureMode = false,
                        capturedImages = emptyList(),
                        captureHint = null,
                        recognitionHint = "已分析 ${images.size} 张照片，请核对下面信息",
                    )
                }
            } catch (e: AiRecognitionException) {
                update { copy(recognizing = false, error = e.message ?: "识别失败，请重试或手动填写") }
            } catch (e: DeviceNotBoundException) {
                update {
                    copy(
                        recognizing = false,
                        error = e.message ?: "设备未绑定，请让家人重新绑定",
                        needsPairing = true,
                    )
                }
            } catch (e: Exception) {
                update { copy(recognizing = false, error = "识别失败，请重试或手动填写") }
            }
        }
    }

    /** 人工确认入库：1 批次 + 1 板上报云端，成功后引导写标签。 */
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
                    candidate = s.aiCandidate ?: MedicineCandidate(),
                    confirmedName = s.name,
                    confirmedProductionDate = s.productionDate.ifBlank { null },
                    confirmedExpiryDate = s.expiryDate.ifBlank { null },
                )
                _uiState.value.copy(
                    saving = false,
                    savedMedicine = saved.medicine,
                    savedPackId = saved.packId,
                )
            } catch (e: DeviceNotBoundException) {
                _uiState.value.copy(
                    saving = false,
                    error = e.message ?: "设备未绑定，请让家人重新绑定",
                    needsPairing = true,
                )
            } catch (e: MedicineRepositoryException) {
                _uiState.value.copy(saving = false, error = e.message ?: "网络异常，请重试")
            } catch (e: Exception) {
                _uiState.value.copy(saving = false, error = "网络异常，请重试")
            }
        }
    }

    /** 进入等待写标签状态：下一次 NFC 事件由页面转成写 UID + 绑定。 */
    fun startTagWrite() = update {
        copy(awaitingTagWrite = true, tagWriteMessage = null, tagWriteError = null)
    }

    /**
     * 离开录入页（返回主页）时取消等待写标签状态。
     * 不取消的话返回后碰一下 NFC，MainActivity 仍会走写标签分支把标签写坏。
     */
    fun cancelTagWrite() = update {
        copy(
            awaitingTagWrite = false,
            bindingTag = false,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    /** NFC 写入结果回调：写成功才继续把 UID 绑定到实物板。 */
    fun onTagWritten(tagUid: String, written: Boolean) {
        if (!written) {
            update { copy(awaitingTagWrite = false, tagWriteError = "标签写入失败，请换个标签或重试") }
            return
        }
        val packId = _uiState.value.savedPackId
        if (packId.isNullOrBlank()) {
            update { copy(awaitingTagWrite = false, tagWriteError = "缺少药板信息，请重新录入") }
            return
        }
        update {
            copy(awaitingTagWrite = false, bindingTag = true, tagWriteMessage = null, tagWriteError = null)
        }
        viewModelScope.launch {
            _uiState.value = try {
                bindTag(tagUid, packId)
                _uiState.value.copy(bindingTag = false, tagWriteMessage = "标签写入成功，可以贴到药盒上了")
            } catch (e: DeviceNotBoundException) {
                _uiState.value.copy(
                    bindingTag = false,
                    tagWriteError = e.message ?: "设备未绑定，请让家人重新绑定",
                    needsPairing = true,
                )
            } catch (e: Exception) {
                _uiState.value.copy(
                    bindingTag = false,
                    tagWriteError = "标签已写入，但同步后台失败，请重试",
                )
            }
        }
    }

    fun clearSaved() = update {
        copy(
            savedMedicine = null,
            savedPackId = null,
            awaitingTagWrite = false,
            bindingTag = false,
            tagWriteMessage = null,
            tagWriteError = null,
        )
    }

    /** 重新配对成功后清除引导标记，避免再次被拉回配对页。 */
    fun clearPairingRequired() = update {
        copy(needsPairing = false, error = null, tagWriteError = null)
    }

    private fun update(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block()
    }
}
