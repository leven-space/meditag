package com.meditag.server.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meditag.server.auth.AiRequestLimiter;
import com.meditag.server.config.AiProperties;
import com.meditag.server.dto.AiRecognitionResponse;
import com.meditag.server.dto.AiRecognitionResponse.CandidateField;
import com.meditag.server.exception.ApiException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 云端 AI 识别代理：设备上传药盒照片/码数据 → 后台实时调百炼多模态模型 → 返回候选字段。
 * AI Key 只在服务端通过环境变量使用，绝不返回给设备、不写日志。
 * 返回结果一律为候选，必须经设备人工确认后才落库。
 */
@Service
public class AiRecognitionService {

    private static final Logger log = LoggerFactory.getLogger(AiRecognitionService.class);
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final Set<String> TEXT_FIELDS = Set.of(
            "name", "spec", "producer", "batchNo", "productionDate", "expiryDate", "traceCode");
    private static final Pattern DATE_YM = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Pattern DATE_YMD = Pattern.compile("^(\\d{4}-\\d{2})-\\d{2}$");
    private static final int MAX_TEXT_LENGTH = 200;
    private static final int MAX_CODE_LENGTH = 200;

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final AiSettingsSupplier settings;
    private final AiRequestLimiter limiter;

    public AiRecognitionService(@Qualifier("aiOkHttpClient") OkHttpClient httpClient,
                                ObjectMapper objectMapper,
                                AiSettingsSupplier settings,
                                AiRequestLimiter limiter) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.settings = settings;
        this.limiter = limiter;
    }

    /**
     * 识别入口：images / image 可同时传，按顺序合并；code 可单独使用。
     *
     * @param principalKey 限流身份键（device:xxx / user:xxx），不参与上游请求
     */
    public AiRecognitionResponse recognize(MultipartFile image, List<MultipartFile> images,
                                           String code, String principalKey) {
        AiProperties properties = settings.current();
        if (!properties.configured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                    "服务端未配置识别密钥");
        }
        List<MultipartFile> files = mergeImages(image, images);
        String safeCode = normalizeCode(code);
        if (files.isEmpty() && safeCode == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "请上传药盒照片或提供包装码");
        }
        validateImages(files, properties);
        limiter.check(principalKey);

        String prompt = buildPrompt(safeCode, properties);
        String requestJson = buildRequest(files, prompt, properties);
        long startedAt = System.nanoTime();
        String responseBody = execute(requestJson, properties);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        AiRecognitionResponse result = parseResponse(responseBody, files.size(), !files.isEmpty(), properties);
        log.info("AI 识别完成 model={} images={} promptVersion={} elapsedMs={}",
                result.model(), result.imageCount(), result.promptVersion(), elapsedMs);
        return result;
    }

    private List<MultipartFile> mergeImages(MultipartFile image, List<MultipartFile> images) {
        List<MultipartFile> merged = new ArrayList<>();
        if (image != null && !image.isEmpty()) {
            merged.add(image);
        }
        if (images != null) {
            for (MultipartFile file : images) {
                if (file != null && !file.isEmpty()) {
                    merged.add(file);
                }
            }
        }
        return merged;
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String trimmed = code.trim();
        if (trimmed.length() > MAX_CODE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "包装码过长，最多 " + MAX_CODE_LENGTH + " 位");
        }
        return trimmed;
    }

    private void validateImages(List<MultipartFile> files, AiProperties properties) {
        if (files.size() > properties.maxImagesOrDefault()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "一次最多上传 " + properties.maxImagesOrDefault() + " 张照片");
        }
        for (MultipartFile file : files) {
            if (file.getSize() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "照片内容为空");
            }
            if (file.getSize() > properties.maxImageBytesOrDefault()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "单张照片不能超过 " + (properties.maxImageBytesOrDefault() / 1024 / 1024) + "MB");
            }
            if (imageMimeType(file) == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "只支持 jpeg/png/webp/bmp 格式的照片");
            }
        }
    }

    /** 统一 MIME：优先 Content-Type，缺省时按文件名后缀兜底。 */
    private String imageMimeType(MultipartFile file) {
        String type = file.getContentType();
        if (type != null) {
            String normalized = type.toLowerCase();
            if (normalized.equals("image/jpg")) {
                return "image/jpeg";
            }
            if (normalized.equals("image/jpeg") || normalized.equals("image/png")
                    || normalized.equals("image/webp") || normalized.equals("image/bmp")) {
                return normalized;
            }
        }
        String name = file.getOriginalFilename();
        if (name == null) {
            return null;
        }
        String lower = name.toLowerCase();
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".bmp")) {
            return "image/bmp";
        }
        return null;
    }

    private String buildPrompt(String code, AiProperties properties) {
        StringBuilder prompt = new StringBuilder(
                properties.promptTemplate() == null ? "" : properties.promptTemplate().trim());
        if (code != null) {
            prompt.append("\n\n包装码数据（供参考，可能不完整）：").append(code);
        }
        return prompt.toString();
    }

    /** 构造 OpenAI 兼容多模态请求：图片以 data URL 内联，避免服务端存储原图。 */
    private String buildRequest(List<MultipartFile> files, String prompt, AiProperties properties) {
        try {
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", "user");
            List<Map<String, Object>> content = new ArrayList<>();
            for (MultipartFile file : files) {
                content.add(Map.of("type", "image_url", "image_url", Map.of(
                        "url", "data:" + imageMimeType(file) + ";base64,"
                                + Base64.getEncoder().encodeToString(file.getBytes()))));
            }
            content.add(Map.of("type", "text", "text", prompt));
            message.put("content", content);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", properties.modelOrDefault());
            body.put("messages", List.of(message));
            body.put("temperature", 0);
            body.put("max_tokens", 800);
            body.put("response_format", Map.of("type", "json_object"));
            return objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "照片读取失败，请重新拍摄");
        }
    }

    private String execute(String requestJson, AiProperties properties) {
        Request request = new Request.Builder()
                .url(properties.chatUrl())
                .header("Authorization", "Bearer " + properties.apiKey())
                .post(RequestBody.create(requestJson, JSON))
                .build();
        okhttp3.Call call = httpClient.newCall(request);
        call.timeout().timeout(properties.timeoutSecondsOrDefault(), TimeUnit.SECONDS);
        try (Response response = call.execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.warn("AI 上游返回异常 status={} model={}", response.code(), properties.modelOrDefault());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_UPSTREAM_ERROR",
                        "识别服务暂时不可用，请重试");
            }
            return body;
        } catch (InterruptedIOException e) {
            log.warn("AI 调用超时 model={} timeoutSeconds={}",
                    properties.modelOrDefault(), properties.timeoutSecondsOrDefault());
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT", "识别超时，请重试");
        } catch (IOException e) {
            log.warn("AI 调用网络异常 model={} error={}", properties.modelOrDefault(), e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_UPSTREAM_ERROR", "识别服务暂时不可用，请重试");
        }
    }

    /** 严格解析并校验模型 JSON：字段白名单、日期格式、置信度范围，任一不合法整次拒绝。 */
    private AiRecognitionResponse parseResponse(String body, int imageCount, boolean hasImages,
                                                AiProperties properties) {
        JsonNode data;
        try {
            String text = extractContent(body);
            data = objectMapper.readTree(text);
        } catch (Exception e) {
            throw invalidResponse();
        }
        if (data == null || !data.isObject()) {
            throw invalidResponse();
        }

        Double confidence = readConfidence(data.get("confidence"));
        Map<String, CandidateField> fields = new LinkedHashMap<>();
        for (String key : TEXT_FIELDS) {
            JsonNode node = data.get(key);
            if (node == null || node.isNull()) {
                continue;
            }
            if (!node.isTextual()) {
                throw invalidResponse();
            }
            String value = node.asText().trim();
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() > MAX_TEXT_LENGTH) {
                throw invalidResponse();
            }
            if (key.equals("productionDate") || key.equals("expiryDate")) {
                value = normalizeDate(value);
            }
            fields.put(key, new CandidateField(value, confidence));
        }
        if (fields.isEmpty() || (hasImages && !fields.containsKey("name"))) {
            throw invalidResponse();
        }
        return new AiRecognitionResponse(fields, "ai_candidate", "fields",
                properties.modelOrDefault(), properties.promptVersionOrDefault(), imageCount);
    }

    /** 从 OpenAI 兼容响应中取 choices[0].message.content，并剥离可能的 Markdown 代码块。 */
    private String extractContent(String body) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        String text;
        if (content.isTextual()) {
            text = content.asText();
        } else if (content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode node : content) {
                if (node.isTextual()) {
                    sb.append(node.asText());
                } else if (node.has("text")) {
                    sb.append(node.get("text").asText());
                }
            }
            text = sb.toString();
        } else {
            text = "";
        }
        text = text.trim();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd > 0) {
                text = text.substring(firstLineEnd + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
            text = text.trim();
        }
        if (text.isEmpty()) {
            throw invalidResponse();
        }
        return text;
    }

    private Double readConfidence(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            throw invalidResponse();
        }
        double value = node.asDouble();
        if (value < 0 || value > 1) {
            throw invalidResponse();
        }
        return value;
    }

    private String normalizeDate(String value) {
        if (DATE_YM.matcher(value).matches()) {
            return value;
        }
        var matcher = DATE_YMD.matcher(value);
        if (matcher.matches()) {
            return matcher.group(1);
        }
        throw invalidResponse();
    }

    private ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_INVALID",
                "识别结果不完整，请重拍清晰照片重试");
    }
}
