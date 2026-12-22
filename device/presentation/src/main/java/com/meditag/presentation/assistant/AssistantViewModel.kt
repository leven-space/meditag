package com.meditag.presentation.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.assistant.AssistantDestination
import com.meditag.domain.usecase.AskAssistantQuestion
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Activity 级全局语音助手 ViewModel（MainActivity 一个实例，跨四个页面存活）：
 * 持有 [AssistantController] 与最新页面快照，向 Compose 暴露对话状态与一次性导航事件。
 */
@HiltViewModel
class AssistantViewModel @Inject constructor(
    askAssistantQuestion: AskAssistantQuestion,
    speechInput: SpeechInput,
    streamingTts: StreamingSpeechSynthesizer,
    voiceGuide: VoiceGuide,
) : ViewModel() {

    private val snapshots = MutableStateFlow(AssistantScreenSnapshots())

    private val _navigationEvents = MutableSharedFlow<AssistantDestination>(extraBufferCapacity = 1)
    val navigationEvents: SharedFlow<AssistantDestination> = _navigationEvents.asSharedFlow()

    private val controller = AssistantController(
        scope = viewModelScope,
        speechInput = speechInput,
        streamingTts = streamingTts,
        voiceGuide = voiceGuide,
        askAssistantQuestion = askAssistantQuestion,
        contextProvider = { AssistantContextBuilder.build(snapshots.value) },
        onNavigate = { destination ->
            // 导航事件由 MainActivity 收集后切页；tryEmit 失败时走 viewModelScope 兜底。
            if (!_navigationEvents.tryEmit(destination)) {
                viewModelScope.launch { _navigationEvents.emit(destination) }
            }
        },
    )

    val uiState: StateFlow<AssistantUiState> = controller.state

    /** MainActivity 在任一页面状态变化时推送最新快照（含当前页面枚举）。 */
    fun updateSnapshots(value: AssistantScreenSnapshots) {
        snapshots.value = value
        controller.updateContextLabel(AssistantContextBuilder.labelOf(AssistantContextBuilder.build(value)))
    }

    fun startSession() = controller.startSession()

    fun stopSession() = controller.stopSession()

    fun primaryAction() = controller.primaryAction()

    /** MainActivity 完成语音导航的切页与旧页面清理后调用，播报导航确认语并续听。 */
    fun confirmNavigation(destination: AssistantDestination) = controller.confirmNavigation(destination)

    fun onMicPermissionDenied() = controller.onMicPermissionDenied()

    override fun onCleared() {
        controller.stopSession()
        super.onCleared()
    }
}
