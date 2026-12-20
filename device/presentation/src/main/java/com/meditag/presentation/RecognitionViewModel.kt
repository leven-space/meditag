package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.repository.DeviceNotBoundException
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.repository.SpeechRepository
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.GetMedicineForRecognition
import com.meditag.presentation.speech.SpeechPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 loadByTagUid，
 * 查到结果后立刻实时调云端合成语音自动播报；「再听一遍」优先重播上次音频，没有音频才重新合成。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val getMedicineForRecognition: GetMedicineForRecognition,
    private val buildAnnouncement: BuildMedicineAnnouncement,
    private val speechRepository: SpeechRepository,
    private val speechPlayer: SpeechPlayer,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val medicineName: String? = null,
        val expiryDate: String? = null,
        val status: ExpiryStatus = ExpiryStatus.UNKNOWN,
        val error: String? = null,
        /** 正在合成/播放语音。 */
        val announcing: Boolean = false,
        /** 语音不可用时的降级提示；不影响药名与效期的大字展示。 */
        val speechError: String? = null,
        /** 设备令牌失效：引导用户回到配对页重新绑定。 */
        val needsPairing: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 上次播报文案与音频：重播时直接复用，避免老人再等一次网络合成。 */
    private var lastAnnouncement: String? = null
    private var lastAudio: ByteArray? = null

    /** 读标签 UID → 实时请求云端解析（uid → pack → medicine）；成功后自动语音播报。 */
    fun loadByTagUid(tagUid: String) {
        speechPlayer.stop()
        lastAnnouncement = null
        lastAudio = null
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState(error = "网络异常，请重试")
            }
            val name = _uiState.value.medicineName ?: return@launch
            announce(buildAnnouncement(name, _uiState.value.expiryDate, _uiState.value.status))
        }
    }

    fun retry(tagUid: String) = loadByTagUid(tagUid)

    /** 「再听一遍」：有上次音频就直接重播，否则重新合成后播放。 */
    fun replaySpeech() {
        val text = lastAnnouncement ?: return
        val cached = lastAudio
        if (cached != null) {
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(speechError = null)
                speechPlayer.play(cached)
            }
        } else {
            viewModelScope.launch { announce(text) }
        }
    }

    /** 合成并播放；任何失败只降级为提示，绝不覆盖已展示的药名/效期/状态。 */
    private suspend fun announce(text: String) {
        lastAnnouncement = text
        _uiState.value = _uiState.value.copy(announcing = true, speechError = null)
        try {
            val audio = speechRepository.synthesize(text)
            lastAudio = audio
            speechPlayer.play(audio)
            _uiState.value = _uiState.value.copy(announcing = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                announcing = false,
                speechError = "语音播报暂不可用，可点「再听一遍」重试",
            )
        }
    }

    /** 离开识别页时停掉正在播的语音，避免回首页后还在念。 */
    fun stopSpeech() {
        speechPlayer.stop()
        _uiState.value = _uiState.value.copy(announcing = false)
    }

    /** 重新配对成功后清除引导标记。 */
    fun clearPairingRequired() {
        _uiState.value = _uiState.value.copy(needsPairing = false, error = null)
    }

    override fun onCleared() {
        speechPlayer.stop()
        super.onCleared()
    }
}
