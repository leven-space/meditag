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

/** 录入端状态机（UDF）：字段由用户确认，AI 候选仅预填、不自动落库。 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val registerMedicine: RegisterMedicine,
    private val bindTag: BindTag,
    private val recognizeMedicine: RecognizeMedicine,
) : ViewModel() {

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
        /** 来源提示：拍照/扫码识别成功后的大字提示。 */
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

    /**
     * 拍照识别：云端识别成功后只预填候选，仍须人工点「确认入库」。
     * 失败大字提示重试，不阻塞手动填写。
     */
    fun recognizePhoto(imageBytes: List<ByteArray>) {
        if (imageBytes.isEmpty()) {
            update { copy(error = "请先拍摄药盒照片") }
            return
        }
        _uiState.value = _uiState.value.copy(recognizing = true, error = null, recognitionHint = null)
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByImage(imageBytes)
                // 复用已有的候选预填逻辑，再叠加识别态字段（纯函数式，避免覆盖丢字段）
                applyCandidate(candidate)
                update { copy(recognizing = false, recognitionHint = "识别完成，请核对下面信息") }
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

    /** 扫码识别：把条码/GS1 码内容交给云端，成功后只预填候选。 */
    fun recognizeCode(code: String) {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) {
            update { copy(error = "未读取到条码，请重试") }
            return
        }
        _uiState.value = _uiState.value.copy(recognizing = true, error = null, recognitionHint = null)
        viewModelScope.launch {
            try {
                val candidate = recognizeMedicine.recognizeByCode(trimmed)
                applyCandidate(candidate)
                update { copy(recognizing = false, recognitionHint = "扫码识别完成，请核对下面信息") }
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
