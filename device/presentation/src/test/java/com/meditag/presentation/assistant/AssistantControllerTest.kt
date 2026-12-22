package com.meditag.presentation.assistant

import com.meditag.domain.assistant.AssistantDestination
import com.meditag.domain.model.AssistantExchange
import com.meditag.domain.model.AssistantPageContext
import com.meditag.domain.repository.AssistantRepository
import com.meditag.domain.usecase.AskAssistantQuestion
import com.meditag.presentation.speech.SpeechInput
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import com.meditag.presentation.speech.VoiceGuide
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantControllerTest {

    private val speechInput = FakeSpeechInput()
    private val tts = FakeStreamingTts()
    private val voiceGuide = FakeVoiceGuide()
    private val repository = FakeAssistantRepository()
    private val navigations = mutableListOf<AssistantDestination>()

    private fun newController(scope: kotlinx.coroutines.CoroutineScope): AssistantController =
        AssistantController(
            scope = scope,
            speechInput = speechInput,
            streamingTts = tts,
            voiceGuide = voiceGuide,
            askAssistantQuestion = AskAssistantQuestion(repository),
            contextProvider = { AssistantPageContext() },
            onNavigate = { navigations += it },
        )

    @Test
    fun `full turn streams answer then auto relistens after tts done`() = runTest {
        val controller = newController(this)

        controller.startSession()
        assertEquals(1, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)

        speechInput.emitResult("布洛芬怎么吃")
        advanceUntilIdle()

        assertEquals(1, repository.answerCalls)
        assertEquals(AssistantPhase.SPEAKING, controller.state.value.phase)
        val answer = controller.state.value.messages.last { !it.fromUser }
        assertTrue(answer.text.contains("一次一片"))

        tts.complete() // 音频播完回调 → 自动续听
        assertEquals(2, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)
    }

    @Test
    fun `navigation command emits destination then confirmation speaks after cleanup`() = runTest {
        val controller = newController(this)

        controller.startSession()
        speechInput.emitResult("打开药箱")
        advanceUntilIdle()

        // 路由命中：只发导航事件，不调 LLM，也不在清理前抢播确认语。
        assertEquals(listOf(AssistantDestination.INVENTORY), navigations)
        assertEquals(0, repository.answerCalls)
        assertTrue(voiceGuide.spoken.isEmpty())

        // Activity 完成切页/清理后调用 confirmNavigation：播报并在播完自动续听。
        controller.confirmNavigation(AssistantDestination.INVENTORY)
        assertTrue(voiceGuide.spoken.single().contains("药箱"))
        assertEquals(2, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)
    }

    @Test
    fun `stop cancels asr tts and answer job and can restart`() = runTest {
        val controller = newController(this)

        controller.startSession()
        speechInput.emitResult("布洛芬怎么吃")
        controller.stopSession() // 回答协程尚未执行即取消
        advanceUntilIdle()

        assertEquals(AssistantPhase.OFF, controller.state.value.phase)
        assertFalse(controller.state.value.active)
        assertTrue(speechInput.stopCount >= 1)
        assertTrue(tts.cancelCount >= 1)

        controller.startSession()
        assertEquals(2, speechInput.startCount)
    }

    @Test
    fun `primary action while listening restarts capture as barge in`() = runTest {
        val controller = newController(this)

        controller.startSession()
        assertEquals(1, speechInput.startCount)
        controller.primaryAction()
        assertEquals(2, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)
    }

    @Test
    fun `two consecutive empty results pause for manual recovery`() = runTest {
        val controller = newController(this)

        controller.startSession()
        speechInput.emitResult("") // 第一次：自动重听（新 ASR 会话替换回调）
        assertEquals(2, speechInput.startCount)
        speechInput.emitResult("") // 第二次：进入暂停态

        assertEquals(AssistantPhase.PAUSED, controller.state.value.phase)
        assertNotNull(controller.state.value.error)

        controller.primaryAction() // 手动恢复
        assertEquals(3, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)
    }

    @Test
    fun `tts failure keeps streamed text and continues listening`() = runTest {
        tts.failOnStart = true
        val controller = newController(this)

        controller.startSession()
        speechInput.emitResult("布洛芬怎么吃")
        advanceUntilIdle()

        assertEquals(2, speechInput.startCount)
        assertEquals(AssistantPhase.LISTENING, controller.state.value.phase)
        assertTrue(controller.state.value.messages.any { !it.fromUser && it.text.contains("一次一片") })
    }

    @Test
    fun `permission denied pauses with readable message without speaking`() = runTest {
        val controller = newController(this)

        controller.startSession()
        controller.onMicPermissionDenied()

        assertEquals(AssistantPhase.PAUSED, controller.state.value.phase)
        assertTrue(controller.state.value.error.orEmpty().contains("麦克风权限"))
        assertEquals(0, voiceGuide.speakCount)
    }

    // ---- Fakes ----

    private class FakeSpeechInput : SpeechInput {
        var startCount = 0
        var stopCount = 0
        private var onPartial: ((String) -> Unit)? = null
        private var onResult: ((String) -> Unit)? = null
        private var onError: ((String) -> Unit)? = null

        override fun start(
            onPartial: (String) -> Unit,
            onResult: (String) -> Unit,
            onError: (String) -> Unit,
        ) {
            startCount++
            this.onPartial = onPartial
            this.onResult = onResult
            this.onError = onError
        }

        override fun stop() {
            stopCount++
        }

        fun emitResult(text: String) = onResult?.invoke(text)

        @Suppress("unused")
        fun emitError(message: String) = onError?.invoke(message)
    }

    private class FakeStreamingTts : StreamingSpeechSynthesizer {
        var startCount = 0
        var cancelCount = 0
        var finishCount = 0
        var failOnStart = false
        val appended = mutableListOf<String>()
        private var onDone: (() -> Unit)? = null
        private var onError: ((String) -> Unit)? = null

        override fun start(onDone: () -> Unit, onError: (String) -> Unit) {
            startCount++
            this.onDone = onDone
            this.onError = onError
            if (failOnStart) onError("语音播报失败")
        }

        override fun append(text: String) {
            appended += text
        }

        override fun finish() {
            finishCount++
        }

        override fun cancel() {
            cancelCount++
        }

        fun complete() = onDone?.invoke()
    }

    private class FakeVoiceGuide : VoiceGuide {
        val spoken = mutableListOf<String>()
        var speakCount = 0
        var stopCount = 0

        override fun speak(text: String, interrupt: Boolean, onDone: (() -> Unit)?) {
            speakCount++
            spoken += text
            onDone?.invoke()
        }

        override fun stop() {
            stopCount++
        }
    }

    private class FakeAssistantRepository : AssistantRepository {
        var answerCalls = 0
        var lastHistory: List<AssistantExchange>? = null
        var lastContext: AssistantPageContext? = null

        override suspend fun answer(
            question: String,
            context: AssistantPageContext,
            history: List<AssistantExchange>,
            onDelta: (String) -> Unit,
        ): String {
            answerCalls++
            lastContext = context
            lastHistory = history
            onDelta(ANSWER)
            return ANSWER
        }

        private companion object {
            const val ANSWER = "一次一片，饭后服用。"
        }
    }
}
