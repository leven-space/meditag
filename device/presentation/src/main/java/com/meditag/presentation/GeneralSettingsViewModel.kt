package com.meditag.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meditag.domain.config.GeneralSettings
import com.meditag.domain.repository.GeneralSettingsRepository
import com.meditag.domain.repository.ReminderScheduler
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 通用设置页状态机：过期提醒开关/时刻、语音语速/音色。
 *
 * - 编辑只改本地草稿，点「保存」才落盘并通过 [ReminderScheduler.reschedule] 重建闹钟；
 * - 「立即检查提醒」复用调度器的真实检查+通知，便于老人确认权限与渠道正常；
 * - 「试听语音」先保存草稿（TTS 从仓储读语速/音色），再走全局同一个流式合成端口。
 */
@HiltViewModel
class GeneralSettingsViewModel @Inject constructor(
    private val settingsRepository: GeneralSettingsRepository,
    private val reminderScheduler: ReminderScheduler,
    private val speechSynthesizer: StreamingSpeechSynthesizer,
) : ViewModel() {

    data class UiState(
        val loaded: Boolean = false,
        val reminderEnabled: Boolean = GeneralSettings.DEFAULT_REMINDER_ENABLED,
        val reminderHour: Int = GeneralSettings.DEFAULT_REMINDER_HOUR,
        val reminderMinute: Int = GeneralSettings.DEFAULT_REMINDER_MINUTE,
        val speechRate: Float = GeneralSettings.DEFAULT_SPEECH_RATE,
        val voiceId: String = GeneralSettings.DEFAULT_VOICE_ID,
        val previewing: Boolean = false,
        /** 保存/测试/试听成功后的轻提示；下一次编辑或 reload 时清除。 */
        val infoMessage: String? = null,
        val errorMessage: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        reload()
    }

    /** 从仓储重新加载（每次打开设置浮层时调用，丢弃未保存草稿）。 */
    fun reload() {
        val settings = settingsRepository.load()
        _uiState.value = UiState(
            loaded = true,
            reminderEnabled = settings.reminderEnabled,
            reminderHour = settings.reminderHour,
            reminderMinute = settings.reminderMinute,
            speechRate = settings.speechRate,
            voiceId = settings.voiceId,
        )
    }

    fun setReminderEnabled(enabled: Boolean) = updateDraft { copy(reminderEnabled = enabled) }

    /** 小时步进（循环 0–23），大按钮 ±1 比滚轮更适合老人精细点击。 */
    fun stepReminderHour(delta: Int) = updateDraft {
        copy(reminderHour = (reminderHour + delta).let { ((it % 24) + 24) % 24 })
    }

    /** 分钟按 5 分钟步进（循环 0–55），避免老人在 60 个数字里微调。 */
    fun stepReminderMinute(delta: Int) = updateDraft {
        val currentStep = reminderMinute / MINUTE_STEP
        val nextStep = (currentStep + delta).let { ((it % MINUTE_STEPS) + MINUTE_STEPS) % MINUTE_STEPS }
        copy(reminderMinute = nextStep * MINUTE_STEP)
    }

    fun setSpeechRate(rate: Float) = updateDraft {
        copy(speechRate = GeneralSettings.sanitizeRate(rate))
    }

    fun setVoice(voiceId: String) = updateDraft { copy(voiceId = voiceId) }

    fun clearMessages() {
        if (_uiState.value.infoMessage != null || _uiState.value.errorMessage != null) {
            _uiState.value = _uiState.value.copy(infoMessage = null, errorMessage = null)
        }
    }

    /** 保存草稿：归一化落盘 → 重建提醒闹钟；返回保存后的设置供 UI 决定是否申请权限。 */
    fun save(): GeneralSettings {
        val current = _uiState.value
        val settings = GeneralSettings(
            reminderEnabled = current.reminderEnabled,
            reminderHour = current.reminderHour,
            reminderMinute = current.reminderMinute,
            speechRate = current.speechRate,
            voiceId = current.voiceId,
        ).sanitized()
        val saved = settingsRepository.save(settings)
        reminderScheduler.reschedule()
        _uiState.value = current.copy(
            reminderHour = saved.reminderHour,
            reminderMinute = saved.reminderMinute,
            speechRate = saved.speechRate,
            voiceId = saved.voiceId,
            infoMessage = "设置已保存",
            errorMessage = null,
        )
        return saved
    }

    /** 立即跑一次真实过期检查并发通知：让用户确认通知权限/渠道与提醒内容。 */
    fun sendTestReminder() {
        save()
        viewModelScope.launch {
            val sent = reminderScheduler.runExpiryCheckAndNotify()
            _uiState.value = _uiState.value.copy(
                infoMessage = if (sent) {
                    "已发出提醒通知，请查看手机通知栏"
                } else {
                    "当前没有过期或临期药品，所以没有发通知"
                },
                errorMessage = null,
            )
        }
    }

    /** 试听当前草稿音色/语速：先保存让合成器读到新参数，再合成一句固定示例。 */
    fun previewVoice() {
        save()
        val state = _uiState.value
        if (state.previewing) return
        speechSynthesizer.cancel()
        _uiState.value = _uiState.value.copy(previewing = true, errorMessage = null)
        speechSynthesizer.start(
            onDone = {
                _uiState.value = _uiState.value.copy(previewing = false, infoMessage = "试听完成")
            },
            onError = { message ->
                _uiState.value = _uiState.value.copy(previewing = false, errorMessage = message)
            },
        )
        val rateText = "%.1f".format(state.speechRate)
        speechSynthesizer.append("您好，我是安心药盒语音助手。当前语速是 $rateText 倍，这个声音您听得清楚吗？")
        speechSynthesizer.finish()
    }

    override fun onCleared() {
        super.onCleared()
        speechSynthesizer.cancel()
    }

    private inline fun updateDraft(block: UiState.() -> UiState) {
        _uiState.value = _uiState.value.block().copy(infoMessage = null, errorMessage = null)
    }

    private companion object {
        const val MINUTE_STEP = 5
        const val MINUTE_STEPS = 60 / MINUTE_STEP
    }
}
