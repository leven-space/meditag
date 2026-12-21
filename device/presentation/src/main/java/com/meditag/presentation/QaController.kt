package com.meditag.presentation

import com.meditag.domain.model.MedicineQaContext
import com.meditag.domain.model.MedicineQaExchange
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.usecase.AskMedicineQuestion
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 识别结果页语音问答控制器（独立协作对象）：
 * 流式 ASR 收音 → 大模型流式回答 → 分句流式 TTS 播报 + 失败回退，全部内聚在此；
 * 通过 [readState]/[writeState] 读写宿主 UiState，不依赖 ViewModel 生命周期细节。
 */
internal class QaController(
    private val scope: CoroutineScope,
    private val speechInput: SpeechInput,
    private val streamingTts: StreamingSpeechSynthesizer,
    private val voiceGuide: VoiceGuide,
    private val askMedicineQuestion: AskMedicineQuestion,
    private val readState: () -> EntryViewModel.UiState,
    private val writeState: (EntryViewModel.UiState) -> Unit,
) {
    private var qaJob: Job? = null
    private var qaListenAttempt = 0

    /** 开始流式收音（麦克风权限由页面先申请）。 */
    fun startListening() {
        val state = readState()
        if (!state.showRecognitionResult || state.qaListening || state.qaThinking) return
        voiceGuide.stop()
        streamingTts.cancel()
        val attempt = ++qaListenAttempt
        update { copy(qaListening = true, qaPartial = "", qaSpeaking = false, qaError = null) }
        speechInput.start(
            onPartial = { text -> onSpeechPartial(attempt, text) },
            onResult = { text -> onSpeechResult(attempt, text) },
            onError = { message -> onSpeechError(attempt, message) },
        )
    }

    /** 再次点击取消收音（不触发提问）。 */
    fun stopListening() {
        if (!readState().qaListening) return
        qaListenAttempt += 1
        speechInput.stop()
        update { copy(qaListening = false, qaPartial = "") }
    }

    /** 麦克风权限被拒：给出可读提示并语音播报，不启动识别。 */
    fun onMicPermissionDenied() {
        val message = "需要麦克风权限才能语音提问，请在系统设置中允许"
        update { copy(qaListening = false, qaPartial = "", qaError = message) }
        voiceGuide.speak(message)
    }

    /** 直接提问（ASR 最终转写或快捷问题按钮）。 */
    fun askQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        val state = readState()
        if (question.isEmpty() || !state.showRecognitionResult || state.qaThinking) return
        ask(question)
    }

    /** 取消问答请求、停止收音与流式播报（不修改状态，由调用方统一清理）。 */
    fun cancelWork() {
        qaListenAttempt += 1
        qaJob?.cancel()
        qaJob = null
        speechInput.stop()
        streamingTts.cancel()
    }

    private fun onSpeechPartial(attempt: Int, text: String) {
        val state = readState()
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaPartial = text) }
    }

    private fun onSpeechResult(attempt: Int, text: String) {
        val state = readState()
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaListening = false, qaPartial = "") }
        val question = text.trim()
        if (question.isEmpty()) {
            val message = "没听清，请再说一遍"
            update { copy(qaError = message) }
            voiceGuide.speak(message)
            return
        }
        ask(question)
    }

    private fun onSpeechError(attempt: Int, message: String) {
        val state = readState()
        if (attempt != qaListenAttempt || !state.showRecognitionResult || !state.qaListening) return
        update { copy(qaListening = false, qaPartial = "", qaError = message) }
        voiceGuide.speak(message)
    }

    /** 记录问题 → 流式回答 → 分句流式播报；TTS 失败时在回答结束后回退系统语音整段播报。 */
    private fun ask(question: String) {
        val state = readState()
        if (state.qaThinking) return
        qaListenAttempt += 1
        speechInput.stop()
        voiceGuide.stop()
        qaJob?.cancel()
        streamingTts.cancel()
        val history = qaHistory(state.qaMessages)
        val context = qaContext(state)
        val splitter = QaSentenceSplitter()
        update {
            copy(
                qaMessages = qaMessages + EntryViewModel.QaMessage(fromUser = true, text = question),
                qaListening = false,
                qaPartial = "",
                qaThinking = true,
                qaSpeaking = true,
                qaError = null,
            )
        }
        val answerBuffer = StringBuilder()
        val ttsFailed = AtomicBoolean(false)
        val streamEnded = AtomicBoolean(false)
        streamingTts.start(
            onDone = { update { copy(qaSpeaking = false) } },
            onError = {
                ttsFailed.set(true)
                update { copy(qaSpeaking = false) }
                // 流式 TTS 在回答结束后才失败：这里补播完整回答；流式中失败则在结束时统一回退
                val answer = answerBuffer.toString().trim()
                if (streamEnded.get() && answer.isNotEmpty()) voiceGuide.speak(answer)
            },
        )
        qaJob = scope.launch {
            try {
                val answer = askMedicineQuestion(question, context, history) { delta ->
                    if (delta.isNotEmpty()) {
                        answerBuffer.append(delta)
                        val current = readState()
                        val streamed = EntryViewModel.QaMessage(fromUser = false, text = answerBuffer.toString())
                        val messages = if (current.qaMessages.lastOrNull()?.fromUser == false) {
                            current.qaMessages.dropLast(1) + streamed
                        } else {
                            current.qaMessages + streamed
                        }
                        writeState(current.copy(qaMessages = messages))
                        splitter.append(delta).forEach { sentence -> streamingTts.append(sentence) }
                    }
                }
                val finalText = answer.trim()
                update {
                    val messages = when {
                        finalText.isEmpty() -> qaMessages
                        qaMessages.lastOrNull()?.fromUser == false ->
                            qaMessages.dropLast(1) + EntryViewModel.QaMessage(fromUser = false, text = finalText)
                        else -> qaMessages + EntryViewModel.QaMessage(fromUser = false, text = finalText)
                    }
                    copy(qaThinking = false, qaMessages = messages)
                }
                streamEnded.set(true)
                if (ttsFailed.get()) {
                    if (finalText.isNotEmpty()) voiceGuide.speak(finalText)
                } else {
                    splitter.flush()?.let { streamingTts.append(it) }
                    streamingTts.finish()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiRecognitionException) {
                streamingTts.cancel()
                val message = e.message ?: EntryViewModel.QA_FAILED
                update { copy(qaThinking = false, qaSpeaking = false, qaError = message) }
                voiceGuide.speak(message)
            } catch (e: Exception) {
                streamingTts.cancel()
                update { copy(qaThinking = false, qaSpeaking = false, qaError = EntryViewModel.QA_FAILED) }
                voiceGuide.speak(EntryViewModel.QA_FAILED)
            }
        }
    }

    /** 把连续的用户提问 + 助手回答配对成历史轮次（未回答的问题不带入下一轮）。 */
    private fun qaHistory(messages: List<EntryViewModel.QaMessage>): List<MedicineQaExchange> {
        val exchanges = mutableListOf<MedicineQaExchange>()
        var pendingQuestion: String? = null
        messages.forEach { message ->
            if (message.fromUser) {
                pendingQuestion = message.text
            } else {
                val question = pendingQuestion
                if (question != null) {
                    exchanges += MedicineQaExchange(question, message.text)
                    pendingQuestion = null
                }
            }
        }
        return exchanges
    }

    private fun qaContext(state: EntryViewModel.UiState): MedicineQaContext = MedicineQaContext(
        name = state.name.trim().ifEmpty { state.instruction?.name.orEmpty() },
        productionDate = state.productionDate.trim().ifEmpty { null },
        expiryDate = state.expiryDate.trim().ifEmpty { null },
        traceCode = state.aiCandidate?.traceCode ?: state.scannedCode,
        instruction = state.instruction,
        fromVideo = RecognitionResultText.isVideoFrames(state.recognitionPhotos),
        today = LocalDate.now(),
    )

    private fun update(block: EntryViewModel.UiState.() -> EntryViewModel.UiState) {
        writeState(readState().block())
    }
}
