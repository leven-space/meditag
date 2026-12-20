package com.meditag.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meditag.server.auth.AiRequestLimiter;
import com.meditag.server.config.AiProperties;
import com.meditag.server.dto.AiRecognitionResponse;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** AI 识别代理：多图/码、模型与提示词版本、强校验、超时、限流、Key 缺失。 */
class AiRecognitionServiceTest {

    private static final String PROMPT = "严格输出药品 JSON";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MockWebServer dashScope;
    private OkHttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        dashScope = new MockWebServer();
        dashScope.start();
        client = new OkHttpClient.Builder()
                .callTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build();
    }

    @AfterEach
    void tearDown() throws Exception {
        dashScope.shutdown();
    }

    private AiProperties properties(String apiKey, int maxImages, int maxRequests, int timeoutSeconds) {
        return new AiProperties(apiKey, dashScope.url("").toString(),
                "/compatible-mode/v1/chat/completions", "qwen4-max", "v2", PROMPT,
                maxImages, 1024 * 1024, timeoutSeconds,
                new AiProperties.RateLimit(maxRequests, 60),
                "http://localhost/tts", "qwen3-tts-flash", "Cherry");
    }

    private AiRecognitionService service(AiProperties properties) {
        AiRequestLimiter limiter = new AiRequestLimiter(Clock.systemUTC(), () -> properties);
        return new AiRecognitionService(client, MAPPER, () -> properties, limiter);
    }

    private ApiException capture(Runnable action) {
        return assertThrows(ApiException.class, action::run);
    }

    private MockMultipartFile image(String name, String contentType, byte[] bytes) {
        return new MockMultipartFile("images", name, contentType, bytes);
    }

    private MockResponse chatResponse(String modelJson) throws Exception {
        String body = MAPPER.writeValueAsString(Map.of(
                "choices", List.of(Map.of("message", Map.of("content", modelJson)))));
        return new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }

    @Test
    void recognizesSingleImageWithStrictFieldsAndPromptVersion() throws Exception {
        dashScope.enqueue(chatResponse(
                "{\"name\":\"阿莫西林胶囊\",\"productionDate\":\"2025-03\","
                        + "\"expiryDate\":\"2027-03\",\"confidence\":0.95}"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        AiRecognitionResponse response = service.recognize(null,
                List.of(image("front.jpg", "image/jpeg", new byte[]{1, 2, 3})), null, "device:d1");

        assertEquals("ai_candidate", response.source());
        assertEquals("fields", response.mode());
        assertEquals("qwen4-max", response.model());
        assertEquals("v2", response.promptVersion());
        assertEquals(1, response.imageCount());
        assertEquals("阿莫西林胶囊", response.fields().get("name").value());
        assertEquals(0.95, response.fields().get("expiryDate").confidence());

        RecordedRequest request = dashScope.takeRequest();
        assertEquals("Bearer test-key", request.getHeader("Authorization"));
        String requestBody = request.getBody().readUtf8();
        assertTrue(requestBody.contains("\"model\":\"qwen4-max\""));
        assertTrue(requestBody.contains("data:image/jpeg;base64,"));
    }

    @Test
    void supportsMultipleImagesAndCodeTogether() throws Exception {
        dashScope.enqueue(chatResponse(
                "{\"name\":\"阿莫西林胶囊\",\"batchNo\":\"B2403\",\"confidence\":0.9}"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        AiRecognitionResponse response = service.recognize(
                image("front.jpg", "image/jpeg", new byte[]{1}),
                List.of(image("back.png", "image/png", new byte[]{2})),
                "6901234567890", "device:d1");

        assertEquals(2, response.imageCount());
        String body = dashScope.takeRequest().getBody().readUtf8();
        assertTrue(body.contains("data:image/jpeg;base64,"));
        assertTrue(body.contains("data:image/png;base64,"));
        assertTrue(body.contains("6901234567890"));
    }

    @Test
    void returns503WhenKeyMissing() {
        AiRecognitionService service = service(properties("", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatus());
        assertEquals("AI_UNAVAILABLE", e.getCode());
        assertEquals(0, dashScope.getRequestCount());
    }

    @Test
    void rejectsEmptyInput() {
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null, List.of(), "  ", "device:d1"));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        assertEquals("VALIDATION_ERROR", e.getCode());
    }

    @Test
    void rejectsTooManyImages() {
        AiRecognitionService service = service(properties("test-key", 2, 10, 5));

        ApiException e = capture(() -> service.recognize(null, List.of(
                image("1.jpg", "image/jpeg", new byte[]{1}),
                image("2.jpg", "image/jpeg", new byte[]{2}),
                image("3.jpg", "image/jpeg", new byte[]{3})), null, "device:d1"));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        assertEquals("VALIDATION_ERROR", e.getCode());
    }

    @Test
    void rejectsNonImageContentType() {
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.txt", "text/plain", new byte[]{1})), null, "device:d1"));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        assertEquals("VALIDATION_ERROR", e.getCode());
    }

    @Test
    void rejectsInvalidJsonResponse() throws Exception {
        dashScope.enqueue(chatResponse("这不是 JSON"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));

        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
        assertEquals("AI_RESPONSE_INVALID", e.getCode());
    }

    @Test
    void rejectsInvalidDateAndMissingNameForImage() throws Exception {
        dashScope.enqueue(chatResponse(
                "{\"name\":\"阿莫西林胶囊\",\"expiryDate\":\"2027年3月\",\"confidence\":0.9}"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));
        assertEquals("AI_RESPONSE_INVALID", e.getCode());

        dashScope.enqueue(chatResponse("{\"expiryDate\":\"2027-03\",\"confidence\":0.9}"));
        ApiException missingName = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));
        assertEquals("AI_RESPONSE_INVALID", missingName.getCode());
    }

    @Test
    void rejectsOutOfRangeConfidence() throws Exception {
        dashScope.enqueue(chatResponse("{\"name\":\"阿莫西林胶囊\",\"confidence\":1.5}"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));

        assertEquals("AI_RESPONSE_INVALID", e.getCode());
    }

    @Test
    void returns502WhenUpstreamFails() {
        dashScope.enqueue(new MockResponse().setResponseCode(500).setBody("{\"error\":\"boom\"}"));
        AiRecognitionService service = service(properties("test-key", 4, 10, 5));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));

        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
        assertEquals("AI_UPSTREAM_ERROR", e.getCode());
    }

    @Test
    void returns504WhenUpstreamTimesOut() {
        dashScope.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        AiRecognitionService service = service(properties("test-key", 4, 10, 1));

        ApiException e = capture(() -> service.recognize(null,
                List.of(image("a.jpg", "image/jpeg", new byte[]{1})), null, "device:d1"));

        assertEquals(HttpStatus.GATEWAY_TIMEOUT, e.getStatus());
        assertEquals("AI_TIMEOUT", e.getCode());
    }

    @Test
    void rateLimitsByPrincipal() throws Exception {
        dashScope.enqueue(chatResponse("{\"name\":\"阿莫西林胶囊\",\"confidence\":0.9}"));
        AiRecognitionService service = service(properties("test-key", 4, 1, 5));
        MultipartFile file = image("a.jpg", "image/jpeg", new byte[]{1});

        service.recognize(null, List.of(file), null, "device:d1");
        ApiException e = capture(() -> service.recognize(null, List.of(file), null, "device:d1"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, e.getStatus());
        assertEquals("AI_RATE_LIMITED", e.getCode());
    }
}
