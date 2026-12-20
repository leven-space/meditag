package com.meditag.app.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 系统 TTS 语音引导：即时播报取景提示（不依赖网络与云端合成，避免引导延迟）。
 * 初始化是异步的：就绪前只保留最新一句待播；引擎缺失/无中文语音包时静默降级（界面字幕仍在）。
 * 所有方法都应在主线程调用（ViewModel 的 UI 回调都在主线程）。
 */
@Singleton
class SystemTtsVoiceGuide @Inject constructor(
    @ApplicationContext context: Context,
) : VoiceGuide {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var ready = false

    @Volatile
    private var unavailable = false

    private var tts: TextToSpeech? = null
    private var pendingText: String? = null
    private var pendingFlush = false

    init {
        val engine = TextToSpeech(context.applicationContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    tts?.let(::configure) ?: run { pendingFlush = true }
                } else {
                    unavailable = true
                }
            }
        }
        tts = engine
        if (pendingFlush) configure(engine)
    }

    private fun configure(engine: TextToSpeech) {
        val language = try {
            engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
        } catch (e: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
            unavailable = true
            return
        }
        // 老人听感：略慢于默认语速，句间清楚
        engine.setSpeechRate(0.92f)
        ready = true
        pendingText?.let { text ->
            pendingText = null
            speak(text, interrupt = true)
        }
    }

    override fun speak(text: String, interrupt: Boolean) {
        if (text.isBlank()) return
        val engine = tts
        if (unavailable) return
        if (!ready || engine == null) {
            // 引擎还在初始化：只保留最新一句，避免排队念过期提示
            pendingText = text
            return
        }
        runCatching {
            if (interrupt) engine.stop()
            engine.speak(
                text,
                if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                UUID.randomUUID().toString(),
            )
        }
    }

    override fun stop() {
        pendingText = null
        runCatching { tts?.stop() }
    }
}
