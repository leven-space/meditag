package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.model.DrugInstruction
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.domain.usecase.BuildMedicineAnnouncement
import com.meditag.domain.usecase.LookupDrugInstruction
import com.meditag.domain.usecase.ReadTaggedMedicine
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/**
 * 识别读取端状态机（UDF + 不可变 State）。碰一碰零点击触发 [loadByTagContent]：
 * 新版自包含载荷优先展示（药名/规格/厂家/效期/追溯码/板号），再按标签 UID 定位本地 板→Pack→Drug，
 * 展示同药其他盒/板数，本地档案与标签不一致时提示重写 → 立刻用系统 TTS 自动播报；
 * 同时后台预取说明书要点，并支持说明书全屏面板与语音问答（与录入结果页共用 [QaController]）。
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    private val readTaggedMedicine: ReadTaggedMedicine,
    private val buildAnnouncement: BuildMedicineAnnouncement,
    private val lookupDrugInstruction: LookupDrugInstruction,
    askMedicineQuestion: AskMedicineQuestion,
    speechInput: SpeechInput,
    streamingTts: StreamingSpeechSynthesizer,
    private val voiceGuide: VoiceGuide,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val medicineName: String? = null,
        val spec: String? = null,
        val producer: String? = null,
        val productionDate: String? = null,
        val expiryDate: String? = null,
        val traceCode: String? = null,
        /** 药板号，如 `1/3`。 */
        val boardLabel: String? = null,
        val status: ExpiryStatus = ExpiryStatus.UNKNOWN,
        val error: String? = null,
        /** 本地档案定位提示（同药其他盒/板数，或本机未找到档案）。 */
        val archiveNotice: String? = null,
        /** 本地档案与标签内容不一致，建议重写标签。 */
        val mismatchWarning: String? = null,
        /** 正在朗读。 */
        val announcing: Boolean = false,
        /** 语音不可用时的降级提示；不影响药名与效期的大字展示。 */
        val speechError: String? = null,
        /** 说明书要点（后台预取；失败不影响主信息展示）。 */
        val instruction: DrugInstruction? = null,
        val instructionLoading: Boolean = false,
        val instructionError: String? = null,
        val showInstruction: Boolean = false,
        /** 问答状态与全屏问答面板开关。 */
        val qa: QaUiState = QaUiState(),
        val showQa: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** 上次播报文案：再听一遍直接重念。 */
    private var lastAnnouncement: String? = null

    /** 当前标签对应的药品上下文（问答/说明书上下文来源）。 */
    private var lastContext: TagContext? = null

    private val qa = QaController(
        scope = viewModelScope,
        speechInput = speechInput,
        streamingTts = streamingTts,
        voiceGuide = voiceGuide,
        askMedicineQuestion = askMedicineQuestion,
        readQa = { _uiState.value.qa },
        writeQa = { q -> _uiState.value = _uiState.value.copy(qa = q) },
        buildContext = ::qaContext,
    )

    /** 标签原文（新版自包含载荷）+ 标签硬件 UID → 载荷展示 + 本地档案定位 → 自动语音播报 + 预取说明书。 */
    fun loadByTagContent(rawTagContent: String, tagUid: String? = null) {
        voiceGuide.stop()
        qa.cancelWork()
        lastAnnouncement = null
        lastContext = null
        val raw = rawTagContent.trim()
        if (raw.isEmpty()) {
            _uiState.value = UiState(error = ReadTaggedMedicine.EMPTY_TAG_MESSAGE)
            voiceGuide.speak(ReadTaggedMedicine.EMPTY_TAG_MESSAGE)
            return
        }
        _uiState.value = UiState(loading = true)
        viewModelScope.launch {
            _uiState.value = try {
                val result = readTaggedMedicine(raw, tagUid)
                lastContext = TagContext(
                    name = result.drugName,
                    productionDate = result.productionDate,
                    expiryDate = result.expiryDate,
                    traceCode = result.traceCode,
                )
                UiState(
                    medicineName = result.drugName,
                    spec = result.spec,
                    producer = result.producer,
                    productionDate = result.productionDate,
                    expiryDate = result.expiryDate,
                    traceCode = result.traceCode,
                    boardLabel = result.boardLabel,
                    status = result.status,
                    archiveNotice = buildArchiveNotice(result),
                    mismatchWarning = if (result.archiveMismatch) {
                        "本机档案和这张标签内容不一致，建议重新写入标签"
                    } else {
                        null
                    },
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
            lastContext?.let(::loadInstruction)
        }
    }

    fun retry(rawTagContent: String, tagUid: String? = null) = loadByTagContent(rawTagContent, tagUid)

    private fun buildArchiveNotice(result: ReadTaggedMedicine.RecognitionResult): String? = when {
        !result.matchedLocal -> "本机药箱里没有找到这盒药的记录，仅按标签内容显示"
        result.otherPackCount > 0 ->
            "这种药药箱里还有 ${result.otherPackCount} 盒，共 ${result.totalBoardCount} 板（已贴 ${result.boundBoardCount} 板）"

        result.totalBoardCount > 0 ->
            "这种药共 ${result.totalBoardCount} 板（已贴 ${result.boundBoardCount} 板）"

        else -> null
    }

    /** 「再听一遍」：用系统 TTS 重念同一句播报文案。 */
    fun replaySpeech() {
        val text = lastAnnouncement ?: return
        announce(text)
    }

    /** 打开说明书全屏面板；尚未查到/上次失败时自动重试一次。 */
    fun openInstruction() {
        val context = lastContext ?: return
        _uiState.value = _uiState.value.copy(showInstruction = true)
        if (_uiState.value.instruction == null && !_uiState.value.instructionLoading) {
            loadInstruction(context)
        }
    }

    fun closeInstruction() {
        _uiState.value = _uiState.value.copy(showInstruction = false)
    }

    /** 重新查询说明书要点（不重新读标签、不打断播报）。 */
    fun retryInstruction() {
        lastContext?.let(::loadInstruction)
    }

    /** 打开语音问答全屏面板并启用问答状态。 */
    fun openQa() {
        if (lastContext == null) return
        _uiState.value = _uiState.value.copy(showQa = true, qa = _uiState.value.qa.copy(enabled = true))
    }

    /** 关闭问答面板并停止收音/播报/请求。 */
    fun closeQa() {
        qa.cancelWork()
        streamingStopVoice()
        _uiState.value = _uiState.value.copy(showQa = false, qa = QaUiState())
    }

    fun startQaListening() = qa.startListening()

    fun stopQaListening() = qa.stopListening()

    fun onQaMicPermissionDenied() = qa.onMicPermissionDenied()

    fun askQaQuestion(rawQuestion: String) = qa.askQuestion(rawQuestion)

    /** 合成并播报由系统 TTS 完成；失败由实现静默降级，不覆盖已展示的药名/效期/状态。 */
    private fun announce(text: String) {
        lastAnnouncement = text
        _uiState.value = _uiState.value.copy(announcing = true, speechError = null)
        voiceGuide.speak(text) {
            _uiState.value = _uiState.value.copy(announcing = false)
        }
    }

    /** 后台预取说明书：失败只记录错误文案，可点「看说明书」重试，不影响主信息。 */
    private fun loadInstruction(context: TagContext) {
        _uiState.value = _uiState.value.copy(instructionLoading = true, instructionError = null)
        viewModelScope.launch {
            try {
                val instruction = lookupDrugInstruction(context.name, context.traceCode)
                _uiState.value = _uiState.value.copy(
                    instructionLoading = false,
                    instruction = instruction,
                    instructionError = if (instruction == null) INSTRUCTION_MISSING else null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    instructionLoading = false,
                    instructionError = e.message ?: INSTRUCTION_FAILED,
                )
            }
        }
    }

    private fun qaContext(): MedicineQaContext {
        val state = _uiState.value
        val context = lastContext
        return MedicineQaContext(
            name = state.medicineName ?: context?.name.orEmpty(),
            productionDate = state.productionDate ?: context?.productionDate,
            expiryDate = state.expiryDate ?: context?.expiryDate,
            traceCode = state.traceCode ?: context?.traceCode,
            instruction = state.instruction,
            fromVideo = false,
            today = LocalDate.now(),
        )
    }

    /** 离开识别页时停掉正在播的语音/问答，避免回首页后还在念。 */
    fun stopSpeech() {
        qa.cancelWork()
        streamingStopVoice()
        _uiState.value = _uiState.value.copy(announcing = false, showQa = false, qa = QaUiState())
    }

    private fun streamingStopVoice() {
        voiceGuide.stop()
    }

    override fun onCleared() {
        qa.cancelWork()
        voiceGuide.stop()
        super.onCleared()
    }

    private data class TagContext(
        val name: String,
        val productionDate: String?,
        val expiryDate: String?,
        val traceCode: String?,
    )

    private companion object {
        const val INSTRUCTION_MISSING = "说明书没查到，可点重新查询"
        const val INSTRUCTION_FAILED = "说明书查询失败，请重试"
    }
}
