package com.meditag.app.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 系统 TTS 语音播报：
 * 1. 作为 [AssetVoiceGuide] 的兜底——预渲染短句未覆盖的动态文案（云端识别失败原因等）由它播报；
 * 2. 即时反馈不依赖网络与云端合成，避免引导延迟；引擎缺失/无中文语音包时静默降级（界面字幕仍在）。
 *
 * 初始化是异步的：就绪前只保留最新一句待播及回调；[VoiceGuide.speak] 的 onDone 在
 * 该句自然播完或失败时回调（主线程），被打断/停止时不回调（调用方自行收起播报状态）。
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
    private var pendingDone: (() -> Unit)? = null
    private var pendingFlush = false
    private val doneCallbacks = mutableMapOf<String, () -> Unit>()

    init {
        val engine = TextToSpeech(context.applicationContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    tts?.let(::configure) ?: run { pendingFlush = true }
                } else {
                    unavailable = true
                    failPending()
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
            failPending()
            return
        }
        // 老人听感：略慢于默认语速，句间清楚
        engine.setSpeechRate(0.92f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finish(utteranceId)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                // 被新一句打断：丢弃旧回调但不触发，避免把新一句的「正在朗读」状态提前收起
                mainHandler.post { utteranceId?.let(doneCallbacks::remove) }
            }
        })
        ready = true
        pendingText?.let { text ->
            val callback = pendingDone
            pendingText = null
            pendingDone = null
            speak(text, interrupt = true, onDone = callback)
        }
    }

    override fun speak(text: String, interrupt: Boolean, onDone: (() -> Unit)?) {
        if (text.isBlank()) {
            onDone?.invoke()
            return
        }
        if (unavailable) {
            onDone?.invoke()
            return
        }
        val engine = tts
        if (!ready || engine == null) {
            // 引擎还在初始化：只保留最新一句与回调，避免排队念过期提示
            pendingText = text
            pendingDone = onDone
            return
        }
        val utteranceId = UUID.randomUUID().toString()
        if (onDone != null) doneCallbacks[utteranceId] = onDone
        val result = runCatching {
            if (interrupt) engine.stop()
            engine.speak(
                text,
                if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                utteranceId,
            )
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.ERROR) {
            doneCallbacks.remove(utteranceId)?.invoke()
        }
    }

    override fun stop() {
        pendingText = null
        pendingDone = null
        doneCallbacks.clear()
        runCatching { tts?.stop() }
    }

    private fun finish(utteranceId: String?) {
        mainHandler.post {
            val id = utteranceId ?: return@post
            doneCallbacks.remove(id)?.invoke()
        }
    }

    /** 引擎不可用时立即回调待播回调，保证调用方的播报状态能收起。 */
    private fun failPending() {
        val callback = pendingDone
        pendingText = null
        pendingDone = null
        callback?.invoke()
    }
}
