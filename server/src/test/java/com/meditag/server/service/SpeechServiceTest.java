package com.meditag.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meditag.server.config.AiProperties;
import com.meditag.server.exception.ApiException;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Base64;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 语音播报代理（OkHttp）：Key 未配置 503、临时 URL 透传、base64 兜底、空文本 400、超时 504。 */
class SpeechServiceTest {

    private MockWebServer dashScope;
    private OkHttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        dashScope = new MockWebServer();
        dashScope.start();
        client = new OkHttpClient.Builder()
                .callTimeout(3, TimeUnit.SECONDS)
                .build();
    }

    @AfterEach
    void tearDown() throws Exception {
        dashScope.shutdown();
    }

    private SpeechService service(String apiKey) {
        AiProperties properties = new AiProperties(apiKey, "http://localhost", "/chat", "qwen4-max", "v1", "prompt",
                4, 1024 * 1024, 5, new AiProperties.RateLimit(10, 60),
                dashScope.url("/tts").toString(), "qwen3-tts-flash", "Cherry");
        return new SpeechService(client, new ObjectMapper(), () -> properties);
    }

    @Test
    void returns503WhenKeyMissing() {
        ApiException e = assertThrows(ApiException.class,
                () -> service("").synthesize("这是阿莫西林胶囊"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatus());
        assertEquals("SPEECH_UNAVAILABLE", e.getCode());
        assertEquals(0, dashScope.getRequestCount());
    }

    @Test
    void rejectsBlankText() {
        ApiException e = assertThrows(ApiException.class,
                () -> service("test-key").synthesize("   "));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        assertEquals("VALIDATION_ERROR", e.getCode());
    }

    @Test
    void downloadsTemporaryAudioUrl() throws Exception {
        byte[] wav = new byte[]{1, 2, 3, 4};
        String audioUrl = dashScope.url("/a.wav").toString();
        dashScope.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"output\":{\"audio\":{\"url\":\"" + audioUrl + "\"}}}"));
        dashScope.enqueue(new MockResponse()
                .setHeader("Content-Type", "audio/wav")
                .setBody(new okio.Buffer().write(wav)));

        SpeechService.SpeechAudio audio = service("test-key").synthesize("这是阿莫西林胶囊");

        assertArrayEquals(wav, audio.data());
        assertEquals("audio/wav", audio.contentType().toString());
        RecordedRequest request = dashScope.takeRequest();
        assertEquals("Bearer test-key", request.getHeader("Authorization"));
        assertTrue(request.getBody().readUtf8().contains("\"voice\":\"Cherry\""));
    }

    @Test
    void fallsBackToBase64Audio() {
        byte[] wav = new byte[]{9, 8, 7};
        String base64 = Base64.getEncoder().encodeToString(wav);
        dashScope.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"output\":{\"audio\":{\"data\":\"" + base64 + "\"}}}"));

        SpeechService.SpeechAudio audio = service("test-key").synthesize("已过期，请勿服用");

        assertArrayEquals(wav, audio.data());
        assertEquals("audio/wav", audio.contentType().toString());
    }

    @Test
    void returns502WhenUpstreamHasNoAudio() {
        dashScope.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"output\":{}}"));

        ApiException e = assertThrows(ApiException.class,
                () -> service("test-key").synthesize("可以放心使用"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
        assertEquals("SPEECH_FAILED", e.getCode());
    }

    @Test
    void returns504WhenUpstreamTimesOut() {
        dashScope.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        AiProperties properties = new AiProperties("test-key", "http://localhost", "/chat", "qwen4-max", "v1",
                "prompt", 4, 1024 * 1024, 1, new AiProperties.RateLimit(10, 60),
                dashScope.url("/tts").toString(), "qwen3-tts-flash", "Cherry");
        OkHttpClient fastClient = client.newBuilder().callTimeout(1, TimeUnit.SECONDS).build();
        SpeechService service = new SpeechService(fastClient, new ObjectMapper(), () -> properties);

        ApiException e = assertThrows(ApiException.class, () -> service.synthesize("测试超时"));
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, e.getStatus());
        assertEquals("SPEECH_FAILED", e.getCode());
    }
}
