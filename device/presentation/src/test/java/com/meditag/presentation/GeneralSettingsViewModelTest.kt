package com.meditag.presentation

import com.meditag.domain.config.GeneralSettings
import com.meditag.domain.repository.GeneralSettingsRepository
import com.meditag.domain.repository.ReminderScheduler
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GeneralSettingsViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads persisted settings into draft`() {
        val repository = FakeSettingsRepository(
            stored = GeneralSettings(reminderHour = 21, reminderMinute = 30, speechRate = 1.2f, voiceId = "longyue_v2"),
        )

        val viewModel = GeneralSettingsViewModel(repository, FakeScheduler(), FakeSynthesizer())
        val state = viewModel.uiState.value

        assertTrue(state.loaded)
        assertEquals(21, state.reminderHour)
        assertEquals(30, state.reminderMinute)
        assertEquals(1.2f, state.speechRate, 0.0001f)
        assertEquals("longyue_v2", state.voiceId)
    }

    @Test
    fun `hour steps wrap around day and minute steps in five minute increments`() {
        val viewModel = createViewModel()

        viewModel.stepReminderHour(1)
        assertEquals(10, viewModel.uiState.value.reminderHour)
        viewModel.stepReminderHour(-11)
        assertEquals(23, viewModel.uiState.value.reminderHour)
        viewModel.stepReminderHour(1)
        assertEquals(0, viewModel.uiState.value.reminderHour)

        viewModel.stepReminderMinute(1)
        assertEquals(5, viewModel.uiState.value.reminderMinute)
        viewModel.stepReminderMinute(11)
        // 5 + 55 = 60 → 循环回 0
        assertEquals(0, viewModel.uiState.value.reminderMinute)
        viewModel.stepReminderMinute(-1)
        assertEquals(55, viewModel.uiState.value.reminderMinute)
    }

    @Test
    fun `save sanitizes persists and reschedules reminder`() {
        val repository = FakeSettingsRepository()
        val scheduler = FakeScheduler()
        val viewModel = GeneralSettingsViewModel(repository, scheduler, FakeSynthesizer())

        viewModel.setReminderEnabled(false)
        viewModel.stepReminderHour(12) // 9 + 12 = 21
        viewModel.setSpeechRate(1.03f) // 吸附到 1.05
        viewModel.setVoice("unknown-voice")
        val saved = viewModel.save()

        assertEquals(false, saved.reminderEnabled)
        assertEquals(21, saved.reminderHour)
        assertEquals(1.05f, saved.speechRate, 0.0001f)
        assertEquals(GeneralSettings.DEFAULT_VOICE_ID, saved.voiceId)
        assertEquals(saved, repository.stored)
        assertEquals(1, scheduler.rescheduleCalls)
        assertEquals("设置已保存", viewModel.uiState.value.infoMessage)
    }

    @Test
    fun `test reminder reports when notification was sent`() {
        val scheduler = FakeScheduler(notifyResult = true)
        val viewModel = GeneralSettingsViewModel(FakeSettingsRepository(), scheduler, FakeSynthesizer())

        viewModel.sendTestReminder()

        assertEquals(1, scheduler.runCheckCalls)
        assertEquals("测试前应先保存并重建闹钟", 1, scheduler.rescheduleCalls)
        assertTrue(viewModel.uiState.value.infoMessage.orEmpty().contains("已发出提醒通知"))
    }

    @Test
    fun `test reminder explains when nothing is due`() {
        val scheduler = FakeScheduler(notifyResult = false)
        val viewModel = GeneralSettingsViewModel(FakeSettingsRepository(), scheduler, FakeSynthesizer())

        viewModel.sendTestReminder()

        assertEquals(1, scheduler.runCheckCalls)
        assertTrue(viewModel.uiState.value.infoMessage.orEmpty().contains("没有过期或临期药品"))
    }

    @Test
    fun `preview saves then streams fixed sentence through synthesizer`() {
        val repository = FakeSettingsRepository()
        val synthesizer = FakeSynthesizer()
        val viewModel = GeneralSettingsViewModel(repository, FakeScheduler(), synthesizer)

        viewModel.setSpeechRate(1.25f)
        viewModel.previewVoice()

        // 试听前先保存，合成器从仓储读参数
        assertEquals(1.25f, repository.stored.speechRate, 0.0001f)
        assertEquals(1, synthesizer.startCalls)
        assertEquals(1, synthesizer.appendCalls)
        assertEquals(1, synthesizer.finishCalls)
        assertTrue("试听文案应包含语速展示：${synthesizer.lastText}", synthesizer.lastText.contains("倍"))
        // 合成完成回调复位 previewing
        assertFalse(viewModel.uiState.value.previewing)
        assertEquals("试听完成", viewModel.uiState.value.infoMessage)
    }

    @Test
    fun `preview error surfaces message and resets previewing`() {
        val synthesizer = FakeSynthesizer(errorOnStart = "音色无效")
        val viewModel = GeneralSettingsViewModel(FakeSettingsRepository(), FakeScheduler(), synthesizer)

        viewModel.previewVoice()

        assertFalse(viewModel.uiState.value.previewing)
        assertEquals("音色无效", viewModel.uiState.value.errorMessage)
    }

    private fun createViewModel(
        repository: GeneralSettingsRepository = FakeSettingsRepository(),
        scheduler: ReminderScheduler = FakeScheduler(),
        synthesizer: StreamingSpeechSynthesizer = FakeSynthesizer(),
    ) = GeneralSettingsViewModel(repository, scheduler, synthesizer)

    private class FakeSettingsRepository(
        stored: GeneralSettings = GeneralSettings(),
    ) : GeneralSettingsRepository {
        var stored: GeneralSettings = stored
            private set
        var saveCalls = 0

        override fun load(): GeneralSettings = stored

        override fun save(settings: GeneralSettings): GeneralSettings {
            saveCalls += 1
            stored = settings.sanitized()
            return stored
        }
    }

    private class FakeScheduler(
        private val notifyResult: Boolean = false,
    ) : ReminderScheduler {
        var rescheduleCalls = 0
        var runCheckCalls = 0

        override fun reschedule() {
            rescheduleCalls += 1
        }

        override suspend fun runExpiryCheckAndNotify(): Boolean {
            runCheckCalls += 1
            return notifyResult
        }
    }

    private class FakeSynthesizer(
        private val errorOnStart: String? = null,
    ) : StreamingSpeechSynthesizer {
        var startCalls = 0
        var appendCalls = 0
        var finishCalls = 0
        var cancelCalls = 0
        var lastText: String = ""

        override fun start(onDone: () -> Unit, onError: (String) -> Unit) {
            startCalls += 1
            if (errorOnStart != null) {
                onError(errorOnStart)
            } else {
                // 模拟流式合成立刻完成
                onDone()
            }
        }

        override fun append(text: String) {
            appendCalls += 1
            lastText = text
        }

        override fun finish() {
            finishCalls += 1
        }

        override fun cancel() {
            cancelCalls += 1
        }
    }
}
