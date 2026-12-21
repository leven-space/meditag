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
import java.util.concurrent.atomic.AtomicBoolean

/** 问答消息：fromUser=true 为用户提问，false 为助手回答。 */
typealias QaMessage = EntryViewModel.QaMessage

internal const val QA_FAILED_MESSAGE = "问答失败，请重试"

/**
 * 药品问答独立状态（与宿主页面无关）：录入结果页与碰一碰识别页共用同一套问答 UI 与状态机。
 * [enabled] 为 false 时忽略收音/提问（页面未展示或未加载药品）。
 */
data class QaUiState(
    val enabled: Boolean = false,
    val messages: List<QaMessage> = emptyList(),
    val listening: Boolean = false,
    val partial: String = "",
    val thinking: Boolean = false,
    val speaking: Boolean = false,
    val error: String? = null,
)

/**
 * 药品语音问答控制器（独立协作对象）：
 * 流式 ASR 收音 → 大模型流式回答 → 分句流式 TTS 播报 + 失败回退，全部内聚在此；
 * 通过 [readQa]/[writeQa]/[buildContext] 与宿主解耦，录入结果页与碰一碰识别页共用。
 */
internal class QaController(
    private val scope: CoroutineScope,
    private val speechInput: SpeechInput,
    private val streamingTts: StreamingSpeechSynthesizer,
    private val voiceGuide: VoiceGuide,
    private val askMedicineQuestion: AskMedicineQuestion,
    private val readQa: () -> QaUiState,
    private val writeQa: (QaUiState) -> Unit,
    private val buildContext: () -> MedicineQaContext,
) {
    private var qaJob: Job? = null
    private var qaListenAttempt = 0

    /** 开始流式收音（麦克风权限由页面先申请）。 */
    fun startListening() {
        val state = readQa()
        if (!state.enabled || state.listening || state.thinking) return
        voiceGuide.stop()
        streamingTts.cancel()
        val attempt = ++qaListenAttempt
        update { copy(listening = true, partial = "", speaking = false, error = null) }
        speechInput.start(
            onPartial = { text -> onSpeechPartial(attempt, text) },
            onResult = { text -> onSpeechResult(attempt, text) },
            onError = { message -> onSpeechError(attempt, message) },
        )
    }

    /** 再次点击取消收音（不触发提问）。 */
    fun stopListening() {
        if (!readQa().listening) return
        qaListenAttempt += 1
        speechInput.stop()
        update { copy(listening = false, partial = "") }
    }

    /** 麦克风权限被拒：给出可读提示并语音播报，不启动识别。 */
    fun onMicPermissionDenied() {
        val message = "需要麦克风权限才能语音提问，请在系统设置中允许"
        update { copy(listening = false, partial = "", error = message) }
        voiceGuide.speak(message)
    }

    /** 直接提问（ASR 最终转写或快捷问题按钮）。 */
    fun askQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        val state = readQa()
        if (question.isEmpty() || !state.enabled || state.thinking) return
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
        val state = readQa()
        if (attempt != qaListenAttempt || !state.enabled || !state.listening) return
        update { copy(partial = text) }
    }

    private fun onSpeechResult(attempt: Int, text: String) {
        val state = readQa()
        if (attempt != qaListenAttempt || !state.enabled || !state.listening) return
        update { copy(listening = false, partial = "") }
        val question = text.trim()
        if (question.isEmpty()) {
            val message = "没听清，请再说一遍"
            update { copy(error = message) }
            voiceGuide.speak(message)
            return
        }
        ask(question)
    }

    private fun onSpeechError(attempt: Int, message: String) {
        val state = readQa()
        if (attempt != qaListenAttempt || !state.enabled || !state.listening) return
        update { copy(listening = false, partial = "", error = message) }
        voiceGuide.speak(message)
    }

    /** 记录问题 → 流式回答 → 分句流式播报；TTS 失败时在回答结束后回退系统语音整段播报。 */
    private fun ask(question: String) {
        val state = readQa()
        if (state.thinking) return
        qaListenAttempt += 1
        speechInput.stop()
        voiceGuide.stop()
        qaJob?.cancel()
        streamingTts.cancel()
        val history = qaHistory(state.messages)
        val context = buildContext()
        val splitter = QaSentenceSplitter()
        update {
            copy(
                messages = messages + QaMessage(fromUser = true, text = question),
                listening = false,
                partial = "",
                thinking = true,
                speaking = true,
                error = null,
            )
        }
        val answerBuffer = StringBuilder()
        val ttsFailed = AtomicBoolean(false)
        val streamEnded = AtomicBoolean(false)
        streamingTts.start(
            onDone = { update { copy(speaking = false) } },
            onError = {
                ttsFailed.set(true)
                update { copy(speaking = false) }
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
                        val current = readQa()
                        val streamed = QaMessage(fromUser = false, text = answerBuffer.toString())
                        val messages = if (current.messages.lastOrNull()?.fromUser == false) {
                            current.messages.dropLast(1) + streamed
                        } else {
                            current.messages + streamed
                        }
                        writeQa(current.copy(messages = messages))
                        splitter.append(delta).forEach { sentence -> streamingTts.append(sentence) }
                    }
                }
                val finalText = answer.trim()
                update {
                    val messages = when {
                        finalText.isEmpty() -> messages
                        messages.lastOrNull()?.fromUser == false ->
                            messages.dropLast(1) + QaMessage(fromUser = false, text = finalText)
                        else -> messages + QaMessage(fromUser = false, text = finalText)
                    }
                    copy(thinking = false, messages = messages)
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
                val message = e.message ?: QA_FAILED_MESSAGE
                update { copy(thinking = false, speaking = false, error = message) }
                voiceGuide.speak(message)
            } catch (e: Exception) {
                streamingTts.cancel()
                update { copy(thinking = false, speaking = false, error = QA_FAILED_MESSAGE) }
                voiceGuide.speak(QA_FAILED_MESSAGE)
            }
        }
    }

    /** 把连续的用户提问 + 助手回答配对成历史轮次（未回答的问题不带入下一轮）。 */
    private fun qaHistory(messages: List<QaMessage>): List<MedicineQaExchange> {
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

    private fun update(block: QaUiState.() -> QaUiState) {
        writeQa(readQa().block())
    }
}
