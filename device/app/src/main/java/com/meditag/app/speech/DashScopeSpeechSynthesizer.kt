package com.meditag.app.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.domain.repository.GeneralSettingsRepository
import com.meditag.presentation.speech.StreamingSpeechSynthesizer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * DashScope 实时语音合成（CosyVoice）实现：结果页问答边生成边播报。
 *
 * - WebSocket 双向流：`run-task`（cosyvoice-v2 / longxiaochun_v2 / pcm 22050）→
 *   收到 `task-started` 后逐句 `continue-task` 送文本 → 全部送完 `finish-task`；
 * - 服务端二进制 PCM 帧按序写入 `AudioTrack`（MODE_STREAM）流式播放；
 * - `task-finished` 且播放头走到已写入帧数后回调 onDone；失败回调 onError（由调用方回退系统 TTS）；
 * - [cancel] 立即停播并关闭连接，丢弃后续音频与回调；只记事件名与错误码，不打印密钥/正文。
 */
@Singleton
class DashScopeSpeechSynthesizer @Inject constructor(
    @Named("realtime") private val client: OkHttpClient,
    private val settingsRepository: AiSettingsRepository,
    private val generalSettingsRepository: GeneralSettingsRepository,
) : StreamingSpeechSynthesizer {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var session: Session? = null

    override fun start(onDone: () -> Unit, onError: (String) -> Unit) {
        cancel()
        val settings = settingsRepository.load()
        if (!settings.isConfigured) {
            onError(ERROR_NOT_CONFIGURED)
            return
        }
        val host = settings.dashScopeHost()
        if (host == null) {
            onError(ERROR_BAD_ENDPOINT)
            return
        }
        // 语速/音色来自通用设置；每次开始播报读取一次，设置页保存后下一轮即生效
        val voiceSettings = generalSettingsRepository.load().sanitized()
        val current = Session(
            taskId = UUID.randomUUID().toString(),
            onDone = onDone,
            onError = onError,
            voice = voiceSettings.voiceId,
            rate = voiceSettings.speechRate.toDouble(),
        )
        synchronized(lock) { session = current }
        val request = Request.Builder()
            .url("wss://$host$INFERENCE_PATH")
            .header("Authorization", "Bearer ${settings.apiKey}")
            .build()
        client.newWebSocket(request, Listener(current))
    }

    override fun append(text: String) {
        val sentence = text.trim()
        if (sentence.isEmpty()) return
        synchronized(lock) {
            val current = session ?: return
            if (current.finishRequested || current.stopped) return
            if (current.started) sendContinueTask(current, sentence) else current.pending += sentence
        }
    }

    override fun finish() {
        synchronized(lock) {
            val current = session ?: return
            if (current.finishRequested || current.stopped) return
            current.finishRequested = true
            if (current.started) sendFinishTask(current)
        }
    }

    override fun cancel() {
        val current = synchronized(lock) {
            val active = session ?: return
            session = null
            active.stopped = true
            active
        }
        runCatching { current.socket?.send(buildCancelTask(current.taskId)) }
        runCatching { current.socket?.close(1000, "cancel") }
        current.socket = null
        stopAndReleaseTrack(current)
        current.executor.shutdown()
    }

    private fun handleEvent(owner: Session, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        val header = json.optJSONObject("header")
        val event = header?.optString("event").orEmpty().ifEmpty { json.optString("event") }
        when (event) {
            "task-started" -> {
                synchronized(lock) {
                    if (session !== owner || owner.stopped) return
                    owner.started = true
                    owner.pending.forEach { sentence -> sendContinueTask(owner, sentence) }
                    owner.pending.clear()
                    if (owner.finishRequested) sendFinishTask(owner)
                }
            }
            "task-finished" -> {
                synchronized(lock) {
                    if (session !== owner || owner.stopped) return
                    owner.taskFinished = true
                }
                // 排到已入队的音频写入之后：此时 writtenBytes 已包含全部 PCM 帧
                runCatching {
                    owner.executor.execute {
                        if (owner.stopped) return@execute
                        owner.totalFrames = (owner.writtenBytes / BYTES_PER_FRAME).toInt()
                        mainHandler.post { awaitPlaybackDrain(owner) }
                    }
                }
            }
            "task-failed", "error" -> {
                Log.w(TAG, "TTS failed: event=$event, code=${header?.optString("error_code")}")
                fail(owner, ERROR_FAILED)
            }
            "result-generated" -> Unit
            else -> Log.d(TAG, "TTS event ignored: $event")
        }
    }

    private fun sendContinueTask(owner: Session, text: String) {
        val payload = JSONObject()
            .put(
                "header",
                JSONObject()
                    .put("action", "continue-task")
                    .put("task_id", owner.taskId)
                    .put("streaming", "duplex"),
            )
            .put("payload", JSONObject().put("input", JSONObject().put("text", text)))
            .toString()
        if (owner.socket?.send(payload) != true) {
            fail(owner, ERROR_NETWORK)
            return
        }
        scheduleAudioTimeout(owner)
    }

    private fun sendFinishTask(owner: Session) {
        if (owner.finishSent) return
        owner.finishSent = true
        val payload = JSONObject()
            .put(
                "header",
                JSONObject()
                    .put("action", "finish-task")
                    .put("task_id", owner.taskId)
                    .put("streaming", "duplex"),
            )
            .put("payload", JSONObject().put("input", JSONObject()))
            .toString()
        if (owner.socket?.send(payload) != true) {
            fail(owner, ERROR_NETWORK)
            return
        }
        if (!owner.finishTimeoutScheduled) {
            owner.finishTimeoutScheduled = true
            mainHandler.postDelayed({
                synchronized(lock) {
                    if (session === owner && !owner.stopped && !owner.taskFinished) {
                        fail(owner, ERROR_TIMEOUT)
                    }
                }
            }, FINISH_TIMEOUT_MS)
        }
    }

    private fun scheduleAudioTimeout(owner: Session) {
        if (owner.audioTimeoutScheduled) return
        owner.audioTimeoutScheduled = true
        mainHandler.postDelayed({
            synchronized(lock) {
                if (session === owner && !owner.stopped && owner.writtenBytes == 0L) {
                    fail(owner, ERROR_TIMEOUT)
                }
            }
        }, AUDIO_TIMEOUT_MS)
    }

    private fun writeAudio(owner: Session, bytes: ByteArray) {
        if (owner.stopped) return
        var track = owner.audioTrack
        if (track == null) {
            track = createAudioTrack()
            if (track == null) {
                fail(owner, ERROR_PLAYBACK)
                return
            }
            owner.audioTrack = track
        }
        val written = runCatching { track.write(bytes, 0, bytes.size) }.getOrDefault(-1)
        if (written < 0) {
            if (!owner.stopped) fail(owner, ERROR_PLAYBACK)
            return
        }
        owner.writtenBytes += written
    }

    private fun createAudioTrack(): AudioTrack? = runCatching {
        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return@runCatching null
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuffer, SAMPLE_RATE))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return@runCatching null
        }
        track.play()
        track
    }.getOrNull()

    private fun awaitPlaybackDrain(owner: Session) {
        if (owner.stopped) return
        val track = owner.audioTrack
        if (track == null) {
            deliverDone(owner)
            return
        }
        val played = runCatching { track.playbackHeadPosition }.getOrDefault(0)
        if (played >= owner.totalFrames) {
            deliverDone(owner)
        } else {
            mainHandler.postDelayed({ awaitPlaybackDrain(owner) }, DRAIN_POLL_MS)
        }
    }

    private fun stopAndReleaseTrack(owner: Session) {
        val track = owner.audioTrack
        owner.audioTrack = null
        if (track == null) return
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
        runCatching { owner.executor.execute { runCatching { track.release() } } }
    }

    private fun deliverDone(owner: Session) {
        synchronized(lock) {
            if (owner.stopped || owner.doneDelivered || session !== owner) return
            owner.doneDelivered = true
            owner.stopped = true
            session = null
        }
        releaseSession(owner, "done") { owner.onDone() }
    }

    private fun fail(owner: Session, message: String) {
        synchronized(lock) {
            if (owner.stopped || owner.failed || session !== owner) return
            owner.failed = true
            owner.stopped = true
            session = null
        }
        releaseSession(owner, "failed") { owner.onError(message) }
    }

    /** 统一收尾：关连接、释放播放器、停线程，再回主线程回调结果。 */
    private fun releaseSession(owner: Session, reason: String, deliver: () -> Unit) {
        runCatching { owner.socket?.close(1000, reason) }
        owner.socket = null
        stopAndReleaseTrack(owner)
        owner.executor.shutdown()
        mainHandler.post(deliver)
    }

    private fun mapFailure(code: Int?): String {
        if (code == null) return ERROR_NETWORK
        return when (code) {
            401, 403 -> "语音播报密钥无效，请到设置里检查"
            404 -> "语音播报服务不可用"
            429 -> "语音播报次数过多，请稍后重试"
            in 500..599 -> "语音播报服务暂时不可用"
            else -> ERROR_NETWORK
        }
    }

    private fun buildRunTask(owner: Session): String = JSONObject()
        .put(
            "header",
            JSONObject()
                .put("action", "run-task")
                .put("task_id", owner.taskId)
                .put("streaming", "duplex"),
        )
        .put(
            "payload",
            JSONObject()
                .put("task_group", "audio")
                .put("task", "tts")
                .put("function", "SpeechSynthesizer")
                .put("model", TTS_MODEL)
                .put("input", JSONObject())
                .put(
                    "parameters",
                    JSONObject()
                        .put("text_type", "PlainText")
                        .put("voice", owner.voice)
                        .put("format", "pcm")
                        .put("sample_rate", SAMPLE_RATE)
                        .put("volume", 60)
                        .put("rate", owner.rate)
                        .put("pitch", 1.0)
                        .put("enable_ssml", false),
                ),
        )
        .toString()

    private fun buildCancelTask(taskId: String): String = JSONObject()
        .put(
            "header",
            JSONObject()
                .put("action", "finish-task")
                .put("task_id", taskId)
                .put("streaming", "duplex"),
        )
        .put("payload", JSONObject().put("input", JSONObject().put("directive", "cancel")))
        .toString()

    private inner class Listener(private val owner: Session) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(lock) {
                if (session !== owner || owner.stopped) {
                    runCatching { webSocket.close(1000, "stale") }
                    return
                }
                owner.socket = webSocket
                webSocket.send(buildRunTask(owner))
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            synchronized(lock) {
                if (session !== owner || owner.stopped) return
            }
            handleEvent(owner, text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (owner.stopped) return
            val audio = bytes.toByteArray()
            if (audio.isEmpty()) return
            runCatching { owner.executor.execute { writeAudio(owner, audio) } }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.w(TAG, "TTS socket failure: ${t.javaClass.simpleName}, http=${response?.code}")
            fail(owner, mapFailure(response?.code))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            fail(owner, ERROR_FAILED)
        }
    }

    private class Session(
        val taskId: String,
        val onDone: () -> Unit,
        val onError: (String) -> Unit,
        val voice: String,
        val rate: Double,
    ) {
        val executor: ExecutorService = Executors.newSingleThreadExecutor()
        @Volatile var stopped = false
        @Volatile var audioTrack: AudioTrack? = null
        @Volatile var writtenBytes = 0L
        @Volatile var totalFrames = 0
        var socket: WebSocket? = null
        var started = false
        var finishRequested = false
        var finishSent = false
        var failed = false
        var doneDelivered = false
        var taskFinished = false
        var audioTimeoutScheduled = false
        var finishTimeoutScheduled = false
        val pending = mutableListOf<String>()
    }

    private companion object {
        const val TAG = "MeditagTts"
        const val INFERENCE_PATH = "/api-ws/v1/inference"
        const val TTS_MODEL = "cosyvoice-v2"
        const val SAMPLE_RATE = 22050
        const val BYTES_PER_FRAME = 2
        const val AUDIO_TIMEOUT_MS = 15_000L
        const val FINISH_TIMEOUT_MS = 20_000L
        const val DRAIN_POLL_MS = 80L

        const val ERROR_NOT_CONFIGURED = "请先在设置里填写 AI 密钥"
        const val ERROR_BAD_ENDPOINT = "AI 接口地址不正确，请到设置里检查"
        const val ERROR_NETWORK = "语音播报网络异常"
        const val ERROR_TIMEOUT = "语音播报超时"
        const val ERROR_PLAYBACK = "语音播放失败"
        const val ERROR_FAILED = "语音播报失败"
    }
}
