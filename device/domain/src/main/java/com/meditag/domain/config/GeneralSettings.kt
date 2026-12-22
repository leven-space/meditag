package com.meditag.domain.config

import kotlin.math.roundToInt

/**
 * 通用本机设置（非敏感，普通 SharedPreferences 存储），与加密的 [AiSettings] 分开：
 * - 过期/临期本地提醒的开关与每日检查时刻；
 * - 全局语音助手 CosyVoice 播报的语速与音色。
 *
 * 全部字段带安全默认值；写入存储与驱动 TTS/AlarmManager 前都应过 [sanitized] 归一化，
 * 避免损坏的本地值把非法参数带给系统服务或远端接口。
 */
data class GeneralSettings(
    val reminderEnabled: Boolean = DEFAULT_REMINDER_ENABLED,
    val reminderHour: Int = DEFAULT_REMINDER_HOUR,
    val reminderMinute: Int = DEFAULT_REMINDER_MINUTE,
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val voiceId: String = DEFAULT_VOICE_ID,
) {

    /** 归一化到合法区间与已知音色；未知音色回退默认，语速吸附到 [RATE_STEP] 刻度。 */
    fun sanitized(): GeneralSettings = copy(
        reminderHour = reminderHour.coerceIn(0, 23),
        reminderMinute = reminderMinute.coerceIn(0, 59),
        speechRate = sanitizeRate(speechRate),
        voiceId = KNOWN_VOICES.firstOrNull { it.id == voiceId }?.id ?: DEFAULT_VOICE_ID,
    )

    /** 一天中的分钟数，供 AlarmManager 计算下一次触发。 */
    val reminderMinuteOfDay: Int get() = reminderHour * 60 + reminderMinute

    companion object {
        const val DEFAULT_REMINDER_ENABLED = true
        const val DEFAULT_REMINDER_HOUR = 9
        const val DEFAULT_REMINDER_MINUTE = 0

        const val DEFAULT_SPEECH_RATE = 1.0f
        const val MIN_SPEECH_RATE = 0.75f
        const val MAX_SPEECH_RATE = 1.5f
        const val RATE_STEP = 0.05f

        /** 与 app 层 DashScope cosyvoice-v2 对应的可选音色（id 为服务端音色名）。 */
        const val DEFAULT_VOICE_ID = "longxiaochun_v2"

        val KNOWN_VOICES: List<VoiceOption> = listOf(
            VoiceOption("longxiaochun_v2", "龙小淳", "温柔亲切 · 默认女声"),
            VoiceOption("longxiaoxia_v2", "龙小夏", "活泼明亮 · 女声"),
            VoiceOption("longyue_v2", "龙悦", "柔和甜美 · 女声"),
            VoiceOption("longcheng_v2", "龙诚", "沉稳可靠 · 男声"),
            VoiceOption("longhua_v2", "龙华", "浑厚稳重 · 男声"),
        )

        /** 语速归一化：非有限值/越界回退默认，其余吸附到 0.05 刻度。 */
        fun sanitizeRate(rate: Float): Float {
            if (!rate.isFinite()) return DEFAULT_SPEECH_RATE
            val snapped = (rate / RATE_STEP).roundToInt() * RATE_STEP
            return snapped.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
        }

        /** 老人友好的 HH:MM 展示（补零）。 */
        fun formatHourMinute(hour: Int, minute: Int): String =
            "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }
}

/** 语音音色选项：[id] 是 CosyVoice 参数值，[displayName]/[description] 用于设置页展示。 */
data class VoiceOption(
    val id: String,
    val displayName: String,
    val description: String,
)
