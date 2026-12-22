package com.meditag.presentation.assistant

import com.meditag.domain.assistant.AssistantDestination
import com.meditag.domain.assistant.AssistantIntentRouter
import com.meditag.domain.model.AssistantExchange
import com.meditag.domain.usecase.AskAssistantQuestion
import com.meditag.presentation.QaSentenceSplitter
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 全局实时语音助手状态机（与具体页面解耦，由 Activity 级 [AssistantViewModel] 持有）：
 *
 * 连续对话循环：[startSession] → 流式 ASR（服务端 VAD 自动断句）→
 * 导航意图先过 [AssistantIntentRouter]（命中则语音导航 + 确认播报），否则 →
 * 流式 LLM 回答 → 分句流式 TTS → TTS 播完自动重新聆听；
 * 任意活动阶段用户点按主按钮都会取消本轮并立即重新聆听（点按打断）。
 *
 * 并发防护采用 attempt 令牌：过期 ASR 回调不得回写状态。
 * TTS 失败时保留文字回答并直接进入下一轮聆听，不回退系统 TTS 整段念稿。
 */
class AssistantController(
    private val scope: CoroutineScope,
    private val speechInput: SpeechInput,
    private val streamingTts: StreamingSpeechSynthesizer,
    private val voiceGuide: VoiceGuide,
    private val askAssistantQuestion: AskAssistantQuestion,
    private val contextProvider: () -> com.meditag.domain.model.AssistantPageContext,
    private val onNavigate: (AssistantDestination) -> Unit,
) {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private var answerJob: Job? = null
    private var listenAttempt = 0
    private var consecutiveListenFailures = 0

    /** 打开助手面板并开始连续聆听；已打开时不重复开麦。 */
    fun startSession() {
        if (_state.value.active && _state.value.phase != AssistantPhase.PAUSED) return
        consecutiveListenFailures = 0
        _state.update { it.copy(active = true, error = null) }
        beginListening()
    }

    /** 关闭面板/退后台：取消收音、模型请求与播报，释放麦克风；对话记录保留。 */
    fun stopSession() {
        listenAttempt += 1
        answerJob?.cancel()
        answerJob = null
        speechInput.stop()
        streamingTts.cancel()
        voiceGuide.stop()
        _state.update { it.copy(active = false, phase = AssistantPhase.OFF, partial = "", error = null) }
    }

    /** 主按钮：暂停/出错态恢复；聆听/思考/播报态点按打断并立即重新聆听。 */
    fun primaryAction() {
        when {
            !_state.value.active || _state.value.phase == AssistantPhase.PAUSED -> startSession()
            else -> beginListening()
        }
    }

    /** 麦克风权限被拒：面板内常驻可读提示，不做语音播报。 */
    fun onMicPermissionDenied() {
        pause("需要麦克风权限才能语音对话，请在系统设置中允许")
    }

    /** 由 ViewModel 在页面上下文变化时同步 Chip 文案。 */
    fun updateContextLabel(label: String) {
        _state.update { it.copy(contextLabel = label) }
    }

    private fun beginListening() {
        if (!_state.value.active) return
        answerJob?.cancel()
        answerJob = null
        // 打断旧的播报/引导与可能残留的 ASR 会话，保证同一时刻只有一个麦克风使用者。
        streamingTts.cancel()
        voiceGuide.stop()
        speechInput.stop()
        val attempt = ++listenAttempt
        _state.update { it.copy(phase = AssistantPhase.LISTENING, partial = "", error = null) }
        speechInput.start(
            onPartial = { text -> if (isCurrent(attempt)) _state.update { it.copy(partial = text) } },
            onResult = { text -> if (isCurrent(attempt)) handleResult(attempt, text) },
            onError = { message -> if (isCurrent(attempt)) handleListenError(message) },
        )
    }

    private fun isCurrent(attempt: Int): Boolean =
        attempt == listenAttempt && _state.value.active && _state.value.phase == AssistantPhase.LISTENING

    private fun handleResult(attempt: Int, rawText: String) {
        val question = rawText.trim()
        _state.update { it.copy(partial = "") }
        if (question.isEmpty()) {
            registerRecoverableListenFailure("没有听清，请再说一遍")
            return
        }
        consecutiveListenFailures = 0
        when (val destination = AssistantIntentRouter.route(question)) {
            null -> askQuestion(question)
            else -> navigate(question, destination)
        }
    }

    private fun handleListenError(message: String) {
        // 密钥/权限类错误重试无意义，立即暂停并引导去设置。
        if (message.contains("密钥") || message.contains("权限")) {
            pause(message)
        } else {
            registerRecoverableListenFailure(message)
        }
    }

    /** 可恢复的聆听失败：第一次静默自动重听，连续达上限后进入暂停态等用户点按。 */
    private fun registerRecoverableListenFailure(message: String) {
        consecutiveListenFailures += 1
        if (consecutiveListenFailures >= MAX_LISTEN_FAILURES) {
            pause(message)
        } else {
            beginListening()
        }
    }

    private fun pause(message: String) {
        listenAttempt += 1
        answerJob?.cancel()
        answerJob = null
        speechInput.stop()
        streamingTts.cancel()
        _state.update { it.copy(active = true, phase = AssistantPhase.PAUSED, partial = "", error = message) }
    }

    /**
     * 命中导航：记录问题并通知 Activity 切页/清理旧页面副作用。
     * 确认语不在此处播报——MainActivity 的导航清理会调用旧页面的 voiceGuide.stop()，
     * 因此由清理完成后的 [confirmNavigation] 播报，避免被掐断。
     */
    private fun navigate(question: String, destination: AssistantDestination) {
        appendMessage(AssistantMessage(fromUser = true, text = question))
        listenAttempt += 1
        speechInput.stop()
        streamingTts.cancel()
        _state.update { it.copy(phase = AssistantPhase.THINKING, error = null) }
        onNavigate(destination)
    }

    /**
     * 页面切换与副作用清理完成后由 ViewModel 调用：播报固定确认短句，
     * 播完（或系统 TTS 不可用立即回调）自动回到连续聆听。
     */
    fun confirmNavigation(destination: AssistantDestination) {
        if (!_state.value.active) return
        _state.update { it.copy(phase = AssistantPhase.SPEAKING, error = null) }
        voiceGuide.speak(confirmationPhrase(destination), interrupt = true) {
            if (_state.value.active) beginListening()
        }
    }

    private fun askQuestion(question: String) {
        listenAttempt += 1
        answerJob?.cancel()
        speechInput.stop()
        voiceGuide.stop()
        streamingTts.cancel()

        val history = pairHistory(_state.value.messages)
        val splitter = QaSentenceSplitter()
        val answerBuffer = StringBuilder()
        val ttsFailed = AtomicBoolean(false)

        appendMessage(AssistantMessage(fromUser = true, text = question))
        _state.update { it.copy(phase = AssistantPhase.THINKING, error = null) }

        streamingTts.start(
            onDone = { if (_state.value.active) beginListening() },
            onError = { ttsFailed.set(true) },
        )

        answerJob = scope.launch {
            try {
                val finalText = askAssistantQuestion(
                    question = question,
                    context = contextProvider(),
                    history = history,
                ) { delta ->
                    if (delta.isNotEmpty()) {
                        answerBuffer.append(delta)
                        upsertAssistantMessage(answerBuffer.toString())
                        splitter.append(delta).forEach { sentence -> streamingTts.append(sentence) }
                        if (_state.value.phase == AssistantPhase.THINKING) {
                            _state.update { it.copy(phase = AssistantPhase.SPEAKING) }
                        }
                    }
                }
                val answer = finalText.trim()
                if (answer.isNotEmpty()) upsertAssistantMessage(answer)
                if (ttsFailed.get()) {
                    // 流式 TTS 不可用：文字回答已展示，不再用系统 TTS 念长答案，直接续听。
                    beginListening()
                } else {
                    splitter.flush()?.let { streamingTts.append(it) }
                    streamingTts.finish()
                    _state.update { it.copy(phase = AssistantPhase.SPEAKING) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                streamingTts.cancel()
                val message = e.message?.takeIf { it.isNotBlank() } ?: QA_FAILED_MESSAGE
                pause(message)
            }
        }
    }

    private fun appendMessage(message: AssistantMessage) {
        _state.update { state ->
            state.copy(messages = (state.messages + message).takeLast(AssistantUiState.MAX_MESSAGES))
        }
    }

    /** 流式增量：末条是助手消息则替换，否则追加一条助手消息。 */
    private fun upsertAssistantMessage(text: String) {
        _state.update { state ->
            val messages = state.messages
            val next = if (messages.lastOrNull()?.fromUser == false) {
                messages.dropLast(1) + AssistantMessage(fromUser = false, text = text)
            } else {
                messages + AssistantMessage(fromUser = false, text = text)
            }
            state.copy(messages = next.takeLast(AssistantUiState.MAX_MESSAGES))
        }
    }

    /** 把连续的用户提问 + 助手回答配对成历史轮次（未回答的问题不带入下一轮）。 */
    private fun pairHistory(messages: List<AssistantMessage>): List<AssistantExchange> {
        val exchanges = mutableListOf<AssistantExchange>()
        var pendingQuestion: String? = null
        messages.forEach { message ->
            if (message.fromUser) {
                pendingQuestion = message.text
            } else {
                val question = pendingQuestion
                if (question != null) {
                    exchanges += AssistantExchange(question, message.text)
                    pendingQuestion = null
                }
            }
        }
        return exchanges
    }

    private fun confirmationPhrase(destination: AssistantDestination): String = when (destination) {
        AssistantDestination.HOME -> "好的，这就回到首页"
        AssistantDestination.ENTRY -> "好的，这就打开药品录入"
        AssistantDestination.RECOGNITION -> "好的，这就打开碰一碰识别"
        AssistantDestination.INVENTORY -> "好的，这就打开我的药箱"
    }

    private companion object {
        const val MAX_LISTEN_FAILURES = 2
        const val QA_FAILED_MESSAGE = "问答失败，请再试一次"
    }
}
