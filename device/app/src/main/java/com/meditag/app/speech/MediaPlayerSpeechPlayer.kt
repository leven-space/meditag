package com.meditag.app.speech

import android.content.Context
import android.media.MediaPlayer
import com.meditag.presentation.speech.SpeechPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * MediaPlayer 播放器：把云端合成的音频字节写入缓存文件后本地播放。
 * 只在主线程持有 MediaPlayer 实例；播放失败静默降级（语音是增强能力，不能挡住看药名）。
 */
class MediaPlayerSpeechPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechPlayer {

    private var player: MediaPlayer? = null

    override suspend fun play(audio: ByteArray) {
        val file = withContext(Dispatchers.IO) {
            File(context.cacheDir, AUDIO_FILE).apply { writeBytes(audio) }
        }
        withContext(Dispatchers.Main) {
            stop()
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp -> runCatching { mp.start() } }
                setOnCompletionListener { stop() }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepareAsync()
            }
        }
    }

    override fun stop() {
        player?.let { mp ->
            runCatching { mp.stop() }
            mp.release()
        }
        player = null
    }

    private companion object {
        /** 单次播报音频，每次覆盖写，不做历史缓存（云端优先，不攒离线资源）。 */
        const val AUDIO_FILE = "announcement.wav"
    }
}
