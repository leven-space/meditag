package com.meditag.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meditag.server.config.AiProperties;
import com.meditag.server.config.SecretDefinitions;
import com.meditag.server.config.SecretDefinitions.SecretDefinition;
import com.meditag.server.dto.SecretTestResponse;
import com.meditag.server.exception.ApiException;
import okhttp3.Call;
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

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 密钥一键连通性测试：用当前生效密钥向百炼 chat completions 发 1 token 探测。
 * 只记录状态码/耗时，绝不打印或返回密钥与上游响应体。
 */
@Service
public class SecretConnectivityTester {

    private static final Logger log = LoggerFactory.getLogger(SecretConnectivityTester.class);
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final RuntimeConfigService runtimeConfig;
    private final SecretStore secretStore;

    public SecretConnectivityTester(@Qualifier("aiOkHttpClient") OkHttpClient httpClient,
                                    ObjectMapper objectMapper,
                                    RuntimeConfigService runtimeConfig,
                                    SecretStore secretStore) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.runtimeConfig = runtimeConfig;
        this.secretStore = secretStore;
    }

    public SecretTestResponse test(String key) {
        SecretDefinition def = SecretDefinitions.require(key);
        String apiKey = secretStore.resolve(def.key())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "SECRET_NOT_CONFIGURED",
                        "请先录入密钥再测试连通性"));
        AiProperties properties = runtimeConfig.current();

        String requestJson;
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", properties.modelOrDefault());
            body.put("messages", List.of(Map.of("role", "user", "content", "ping")));
            body.put("max_tokens", 1);
            body.put("temperature", 0);
            requestJson = objectMapper.writeValueAsString(body);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "SECRET_TEST_FAILED", "测试请求构造失败");
        }

        Request request;
        try {
            request = new Request.Builder()
                    .url(properties.chatUrl())
                    .header("Authorization", "Bearer " + apiKey)
                    .post(RequestBody.create(requestJson, JSON))
                    .build();
        } catch (IllegalArgumentException e) {
            return new SecretTestResponse(false, "接口地址格式不正确", 0, null);
        }

        Call call = httpClient.newCall(request);
        int timeoutSeconds = Math.min(Math.max(properties.timeoutSecondsOrDefault(), 5), 30);
        call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS);
        long startedAt = System.nanoTime();
        try (Response response = call.execute()) {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            int status = response.code();
            if (response.isSuccessful()) {
                log.info("密钥连通性测试成功 key={} model={} status={} elapsedMs={}",
                        def.key(), properties.modelOrDefault(), status, elapsedMs);
                return new SecretTestResponse(true,
                        "连接成功（模型 " + properties.modelOrDefault() + "）", elapsedMs, status);
            }
            String reason = switch (status) {
                case 401, 403 -> "密钥无效或没有访问权限";
                case 404 -> "接口地址或模型不可用";
                case 429 -> "请求过于频繁";
                default -> "上游返回异常";
            };
            log.warn("密钥连通性测试失败 key={} status={} elapsedMs={}", def.key(), status, elapsedMs);
            return new SecretTestResponse(false, reason + "（HTTP " + status + "）", elapsedMs, status);
        } catch (InterruptedIOException e) {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            log.warn("密钥连通性测试超时 key={} elapsedMs={}", def.key(), elapsedMs);
            return new SecretTestResponse(false, "连接超时，请检查网络或 Base URL", elapsedMs, null);
        } catch (IOException e) {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            log.warn("密钥连通性测试网络异常 key={} error={}",
                    def.key(), e.getClass().getSimpleName());
            return new SecretTestResponse(false, "无法连接上游服务，请检查网络或 Base URL", elapsedMs, null);
        }
    }
}
