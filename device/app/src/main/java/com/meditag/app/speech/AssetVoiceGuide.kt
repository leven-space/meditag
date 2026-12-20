package com.meditag.app.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.meditag.presentation.speech.VoiceGuide
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.util.ArrayDeque
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 预渲染语音引导播放器（[VoiceGuide] 主实现）：
 * - 固定引导短句从 `assets/voice` 按 `manifest.json` 的「文案 → 文件」精确匹配，本地 AAC 即点即播，
 *   不依赖网络与各 ROM 自带 TTS 引擎，音色与语速在打包时就固定；
 * - 未收录文案（如云端识别失败原因等动态文本）或资源读取失败时自动退回 [SystemTtsVoiceGuide]，保证不哑火；
 * - 同一时刻只播一段：interrupt=true 打断当前并清空队列，false 排队顺序播放；
 * - [VoiceGuide.speak] 的 onDone 在该句自然播完或失败时回调（主线程），被打断/停止时不回调。
 *
 * 公开方法可在任意线程调用，内部统一切回主线程执行 MediaPlayer 操作。
 */
@Singleton
class AssetVoiceGuide @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fallback: SystemTtsVoiceGuide,
) : VoiceGuide {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<Clip>()
    private var player: MediaPlayer? = null
    private val clips: Map<String, String> = loadClips()

    override fun speak(text: String, interrupt: Boolean, onDone: (() -> Unit)?) {
        if (text.isBlank()) {
            onDone?.invoke()
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { speak(text, interrupt, onDone) }
            return
        }
        val file = clips[text]
        if (file == null) {
            if (interrupt) {
                pending.clear()
                stopClip()
            }
            fallback.speak(text, interrupt, onDone)
            return
        }
        fallback.stop()
        if (interrupt) {
            pending.clear()
            stopClip()
            startClip(Clip(text, file, onDone))
        } else if (player == null) {
            startClip(Clip(text, file, onDone))
        } else {
            pending.addLast(Clip(text, file, onDone))
        }
    }

    override fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stop() }
            return
        }
        pending.clear()
        stopClip()
        fallback.stop()
    }

    private fun startClip(clip: Clip) {
        stopClip()
        try {
            val afd = context.assets.openFd("$ASSET_DIR/${clip.file}")
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            } finally {
                afd.close()
            }
            mp.setOnCompletionListener { finished ->
                if (player === finished) player = null
                runCatching { finished.release() }
                clip.onDone?.invoke()
                playNext()
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (player === failed) player = null
                runCatching { failed.release() }
                // 本地资源解码失败：同一句退回系统 TTS，完成后再回调 onDone
                fallback.speak(clip.text, interrupt = true, onDone = clip.onDone)
                true
            }
            player = mp
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            player = null
            fallback.speak(clip.text, interrupt = true, onDone = clip.onDone)
        }
    }

    private fun playNext() {
        val next = pending.pollFirst() ?: return
        startClip(next)
    }

    private fun stopClip() {
        player?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        player = null
    }

    /** manifest.json 缺失或损坏时返回空表，全部走系统 TTS 兜底，不影响主流程。 */
    private fun loadClips(): Map<String, String> = try {
        val json = context.assets.open("$ASSET_DIR/$MANIFEST")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val clipsJson = JSONObject(json).optJSONObject("clips") ?: JSONObject()
        buildMap {
            clipsJson.keys().forEach { key ->
                val file = clipsJson.optString(key)
                if (file.isNotBlank()) put(key, file)
            }
        }
    } catch (e: Exception) {
        emptyMap()
    }

    private data class Clip(
        val text: String,
        val file: String,
        val onDone: (() -> Unit)?,
    )

    private companion object {
        const val ASSET_DIR = "voice"
        const val MANIFEST = "manifest.json"
    }
}
