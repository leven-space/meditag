package com.meditag.server.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meditag.server.config.AiProperties;
import com.meditag.server.exception.ApiException;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 云端语音播报代理：设备传播报文本 → 后台调百炼（DashScope）语音合成 → 回传音频字节。
 * AI Key 只在此处通过环境变量使用，绝不返回给设备、不写日志。
 * 未配置 Key 时返回 503，不影响识别结果展示。外部调用统一走 OkHttp 长耗时 client。
 */
@Service
public class SpeechService {

    /** 单次播报文本上限：识别播报只有一句话，超长视为异常输入，避免被当成通用 TTS 代理刷额度。 */
    private static final int MAX_CHARS = 200;
    private static final okhttp3.MediaType JSON = okhttp3.MediaType.get("application/json; charset=utf-8");
    private static final MediaType WAV = MediaType.parseMediaType("audio/wav");

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final AiSettingsSupplier settings;

    public SpeechService(@Qualifier("aiOkHttpClient") OkHttpClient httpClient,
                         ObjectMapper objectMapper,
                         AiSettingsSupplier settings) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.settings = settings;
    }

    /** 合成结果：音频字节 + 上游给出的 MIME 类型。 */
    public record SpeechAudio(byte[] data, MediaType contentType) {
    }

    /** 文本 → 音频。Key 未配置 503，上游异常/无音频 502，参数非法 400。 */
    public SpeechAudio synthesize(String text) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "播报文本不能为空");
        }
        if (content.length() > MAX_CHARS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "播报文本过长，最多 " + MAX_CHARS + " 字");
        }
        AiProperties properties = settings.current();
        if (!properties.configured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SPEECH_UNAVAILABLE",
                    "服务端未配置语音合成密钥");
        }

        JsonNode audio = requestSynthesis(content, properties);
        String url = audio.path("url").asText("");
        if (!url.isBlank()) {
            return download(url);
        }
        String base64 = audio.path("data").asText("");
        if (!base64.isBlank()) {
            return new SpeechAudio(Base64.getDecoder().decode(base64), WAV);
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成无音频返回，请重试");
    }

    /** 调 DashScope 多模态生成接口的同步语音合成，取 output.audio 节点。 */
    private JsonNode requestSynthesis(String text, AiProperties properties) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("text", text);
        input.put("voice", properties.speechVoice());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.speechModel());
        body.put("input", input);

        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成请求构造失败，请重试");
        }
        Request request = new Request.Builder()
                .url(properties.speechEndpoint())
                .header("Authorization", "Bearer " + properties.apiKey())
                .post(RequestBody.create(json, JSON))
                .build();
        try (Response response = httpClient.newCall(request).execute()) {
            String payload = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成服务异常，请重试");
            }
            JsonNode root = objectMapper.readTree(payload);
            return root.path("output").path("audio");
        } catch (InterruptedIOException e) {
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "SPEECH_FAILED", "语音合成超时，请重试");
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成服务异常，请重试");
        }
    }

    /** DashScope 通常返回临时音频 URL，服务端下载后直接透传给设备。 */
    private SpeechAudio download(String url) {
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成音频下载失败，请重试");
            }
            byte[] data = response.body().bytes();
            if (data.length == 0) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成音频为空，请重试");
            }
            MediaType type = response.body().contentType() == null
                    ? WAV : MediaType.parseMediaType(response.body().contentType().toString());
            return new SpeechAudio(data, type);
        } catch (InterruptedIOException e) {
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "SPEECH_FAILED", "语音合成超时，请重试");
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "SPEECH_FAILED", "语音合成音频下载失败，请重试");
        }
    }
}
