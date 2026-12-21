package com.meditag.app.speech

import com.meditag.presentation.speech.SpeechInput
import javax.inject.Inject

/**
 * 已由 [DashScopeSpeechRecognizer] 取代，保留仅为兼容旧引用（不再被 Hilt 绑定）。
 */
@Deprecated("Use DashScopeSpeechRecognizer")
class SystemSpeechInput @Inject constructor(
    private val delegate: DashScopeSpeechRecognizer,
) : SpeechInput by delegate
