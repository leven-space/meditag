package com.meditag.app.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.meditag.domain.repository.AiSettingsRepository
import com.meditag.presentation.speech.SpeechInput
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * DashScope 实时语音识别（Qwen-ASR-Realtime）实现：结果页语音提问使用。
 *
 * - WebSocket 双向流：16kHz 单声道 PCM16 按 100ms 分片 Base64 持续上送，服务端 VAD 自动断句；
 * - `input_audio_transcription.text`（text + stash）实时回调 onPartial 做页面预览，
 *   `completed.transcript` 作为最终问题回调 onResult，随后发送 `session.finish` 优雅收尾；
 * - 所有回调切回主线程；[stop] 关闭连接与录音并丢弃后续回调，避免旧结果回写。
 * - 只记事件类型与错误码，绝不打印 API Key 或转写正文。
 */
@Singleton
class DashScopeSpeechRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("realtime") private val client: OkHttpClient,
    private val settingsRepository: AiSettingsRepository,
) : SpeechInput {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 当前会话只在主线程读写；Socket 回调统一 post 回主线程处理。 */
    private var session: Session? = null

    override fun start(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { start(onPartial, onResult, onError) }
            return
        }
        stopInternal()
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
        val current = Session(onPartial, onResult, onError)
        session = current
        val request = Request.Builder()
            .url("wss://$host$REALTIME_PATH?model=$ASR_MODEL")
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("OpenAI-Beta", "realtime=v1")
            .build()
        // 连接/会话建立超时与最长收音时长：超时给可读提示，不让老人干等
        mainHandler.postDelayed({
            if (session === current && !current.updated) fail(current, ERROR_CONNECT_TIMEOUT)
        }, CONNECT_TIMEOUT_MS)
        mainHandler.postDelayed({
            if (session === current && !current.resultDelivered) fail(current, ERROR_NO_MATCH)
        }, LISTEN_TIMEOUT_MS)
        current.socket = client.newWebSocket(request, Listener(current))
    }

    override fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stop() }
            return
        }
        stopInternal()
    }

    private fun handleEvent(owner: Session, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (val type = json.optString("type")) {
            "session.updated" -> {
                owner.updated = true
                startRecording(owner)
            }
            "conversation.item.input_audio_transcription.text" -> {
                if (owner.resultDelivered) return
                val partial = json.optString("text") + json.optString("stash")
                if (partial.isNotBlank()) owner.onPartial(partial)
            }
            "conversation.item.input_audio_transcription.completed" -> {
                if (owner.resultDelivered) return
                owner.resultDelivered = true
                val transcript = json.optString("transcript").trim()
                stopRecording(owner)
                runCatching { owner.socket?.send(buildSessionFinish()) }
                owner.onResult(transcript)
                // 等 session.finished 优雅收尾，超时直接关闭连接
                mainHandler.postDelayed({
                    if (session === owner) cleanup(owner)
                }, FINISH_CLOSE_DELAY_MS)
            }
            "conversation.item.input_audio_transcription.failed" -> {
                Log.w(TAG, "ASR transcription failed")
                fail(owner, ERROR_NO_MATCH)
            }
            "session.finished" -> {
                if (session === owner) cleanup(owner)
            }
            "error" -> {
                val error = json.optJSONObject("error")
                Log.w(TAG, "ASR error: type=${error?.optString("type")}, code=${error?.optString("code")}")
                fail(owner, ERROR_FAILED)
            }
            "session.created",
            "input_audio_buffer.speech_started",
            "input_audio_buffer.speech_stopped",
            "input_audio_buffer.committed",
            "conversation.item.created",
            -> Unit
            else -> Log.d(TAG, "ASR event ignored: $type")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording(owner: Session) {
        if (session !== owner || owner.recording) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail(owner, ERROR_PERMISSION)
            return
        }
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            fail(owner, ERROR_AUDIO)
            return
        }
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, CHUNK_BYTES * 2),
            )
        }.getOrNull()
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            fail(owner, ERROR_AUDIO)
            return
        }
        owner.recorder = record
        owner.recording = true
        owner.recordThread = Thread({
            try {
                record.startRecording()
                val buffer = ByteArray(CHUNK_BYTES)
                while (owner.recording) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (read == 0) continue
                    val pcm = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val audio = Base64.encodeToString(pcm, Base64.NO_WRAP)
                    val sent = owner.socket?.send(buildAudioAppend(audio)) ?: false
                    if (!sent) break
                }
            } catch (e: Exception) {
                // 取消/关闭时 read 会抛异常，属正常收尾
                Log.d(TAG, "ASR recording stopped: ${e.javaClass.simpleName}")
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
            }
        }, "meditag-asr-record").also { it.start() }
    }

    private fun stopRecording(owner: Session) {
        owner.recording = false
        owner.recorder?.let { record -> runCatching { record.stop() } }
        owner.recorder = null
    }

    private fun cleanup(owner: Session) {
        owner.recording = false
        owner.recorder?.let { record -> runCatching { record.stop() } }
        owner.recorder = null
        owner.socket?.let { socket -> runCatching { socket.close(1000, "done") } }
        owner.socket = null
        if (session === owner) session = null
    }

    private fun stopInternal() {
        session?.let { cleanup(it) }
        session = null
    }

    private fun fail(owner: Session, message: String) {
        if (session !== owner) return
        cleanup(owner)
        owner.onError(message)
    }

    private fun mapFailure(code: Int?): String {
        if (code == null) return "语音识别网络异常，请重试"
        return when (code) {
            401, 403 -> "语音识别密钥无效，请到设置里检查"
            404 -> "语音识别服务不可用，请检查设置"
            429 -> "语音识别次数过多，请稍后重试"
            in 500..599 -> "语音识别服务暂时不可用，请重试"
            else -> "语音识别网络异常，请重试"
        }
    }

    private fun buildSessionUpdate(): String = JSONObject()
        .put("event_id", eventId())
        .put("type", "session.update")
        .put(
            "session",
            JSONObject()
                .put("input_audio_format", "pcm")
                .put("sample_rate", SAMPLE_RATE)
                .put("input_audio_transcription", JSONObject().put("language", "zh"))
                .put(
                    "turn_detection",
                    JSONObject()
                        .put("type", "server_vad")
                        .put("threshold", 0.0)
                        .put("silence_duration_ms", VAD_SILENCE_MS),
                ),
        )
        .toString()

    private fun buildAudioAppend(audioBase64: String): String = JSONObject()
        .put("event_id", eventId())
        .put("type", "input_audio_buffer.append")
        .put("audio", audioBase64)
        .toString()

    private fun buildSessionFinish(): String = JSONObject()
        .put("event_id", eventId())
        .put("type", "session.finish")
        .toString()

    private fun eventId(): String = "event_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private inner class Listener(private val owner: Session) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            mainHandler.post {
                if (session !== owner) {
                    runCatching { webSocket.close(1000, "stale") }
                    return@post
                }
                owner.socket = webSocket
                webSocket.send(buildSessionUpdate())
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            mainHandler.post {
                if (session === owner) handleEvent(owner, text)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.w(TAG, "ASR socket failure: ${t.javaClass.simpleName}, http=${response?.code}")
            mainHandler.post {
                if (session === owner) fail(owner, mapFailure(response?.code))
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            mainHandler.post {
                if (session !== owner) return@post
                if (owner.resultDelivered) cleanup(owner) else fail(owner, ERROR_CLOSED)
            }
        }
    }

    private class Session(
        val onPartial: (String) -> Unit,
        val onResult: (String) -> Unit,
        val onError: (String) -> Unit,
    ) {
        var socket: WebSocket? = null
        var recorder: AudioRecord? = null
        var recordThread: Thread? = null
        var updated = false
        @Volatile var recording = false
        var resultDelivered = false
    }

    private companion object {
        const val TAG = "MeditagAsr"
        const val REALTIME_PATH = "/api-ws/v1/realtime"
        const val ASR_MODEL = "qwen3-asr-flash-realtime"
        const val SAMPLE_RATE = 16000

        /** 100ms 单声道 PCM16 = 16000 × 0.1 × 2 字节。 */
        const val CHUNK_BYTES = 3200
        const val VAD_SILENCE_MS = 400
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val LISTEN_TIMEOUT_MS = 30_000L
        const val FINISH_CLOSE_DELAY_MS = 1_500L

        const val ERROR_NOT_CONFIGURED = "请先在设置里填写 AI 密钥"
        const val ERROR_BAD_ENDPOINT = "AI 接口地址不正确，请到设置里检查"
        const val ERROR_PERMISSION = "需要麦克风权限才能语音提问，请在系统设置中允许"
        const val ERROR_AUDIO = "麦克风读取失败，请重试"
        const val ERROR_NO_MATCH = "没听清，请再说一遍"
        const val ERROR_CONNECT_TIMEOUT = "语音识别超时，请重试"
        const val ERROR_CLOSED = "语音识别失败，请重试"
        const val ERROR_FAILED = "语音识别失败，请重试"
    }
}
