package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 [loadByTagContent]：
 * 标签自包含载荷优先、历史 UID 走本地档案反查 → 查到后立刻用系统 TTS 自动播报；
 * 「再听一遍」直接重念同一句，不联网、不再合成音频。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val readTaggedMedicine: ReadTaggedMedicine,
    private val buildAnnouncement: BuildMedicineAnnouncement,
    private val voiceGuide: VoiceGuide,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val medicineName: String? = null,
        val expiryDate: String? = null,
        val status: ExpiryStatus = ExpiryStatus.UNKNOWN,
        val error: String? = null,
        /** 正在朗读。 */
        val announcing: Boolean = false,
        /** 语音不可用时的降级提示；不影响药名与效期的大字展示。 */
        val speechError: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 上次播报文案：再听一遍直接重念。 */
    private var lastAnnouncement: String? = null

    /** 标签原文（自包含载荷 JSON 或历史 UID）→ 本地解析 → 自动语音播报。 */
    fun loadByTagContent(rawTagContent: String) {
        voiceGuide.stop()
        lastAnnouncement = null
        val raw = rawTagContent.trim()
        if (raw.isEmpty()) {
            _uiState.value = UiState(error = ReadTaggedMedicine.EMPTY_TAG_MESSAGE)
            voiceGuide.speak(ReadTaggedMedicine.EMPTY_TAG_MESSAGE)
            return
        }
        _uiState.value = UiState(loading = true)
        viewModelScope.launch {
            _uiState.value = try {
                val result = readTaggedMedicine(raw)
                UiState(
                    medicineName = result.medicine.name,
                    expiryDate = result.medicine.expiryDate,
                    status = result.status,
                )
            } catch (e: MedicineRepositoryException) {
                val message = e.message ?: "读取失败，请重试"
                voiceGuide.speak(message)
                UiState(error = message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = "读取失败，请重试"
                voiceGuide.speak(message)
                UiState(error = message)
            }
            val state = _uiState.value
            val name = state.medicineName ?: return@launch
            announce(buildAnnouncement(name, state.expiryDate, state.status))
        }
    }

    fun retry(rawTagContent: String) = loadByTagContent(rawTagContent)

    /** 「再听一遍」：用系统 TTS 重念同一句播报文案。 */
    fun replaySpeech() {
        val text = lastAnnouncement ?: return
        announce(text)
    }

    /** 合成并播报由系统 TTS 完成；失败由实现静默降级，不覆盖已展示的药名/效期/状态。 */
    private fun announce(text: String) {
        lastAnnouncement = text
        _uiState.value = _uiState.value.copy(announcing = true, speechError = null)
        voiceGuide.speak(text) {
            _uiState.value = _uiState.value.copy(announcing = false)
        }
    }

    /** 离开识别页时停掉正在播的语音，避免回首页后还在念。 */
    fun stopSpeech() {
        voiceGuide.stop()
        _uiState.value = _uiState.value.copy(announcing = false)
    }

    override fun onCleared() {
        voiceGuide.stop()
        super.onCleared()
    }
}
