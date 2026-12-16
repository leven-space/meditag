package com.meditag.server.service;

import com.meditag.server.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

/**
 * 云端 AI 识别代理：设备上传照片/码数据 → 后台调百炼视觉模型 → 返回候选字段。
 * AI Key 只在此处通过环境变量使用，绝不返回给设备、不写日志。
 * MVP 为骨架：未配置 Key 时返回 503；配置后接入真实模型调用。
 * mode=vision 为 M1 视觉降级认药，本版只留接口形态（501），且不产出任何效期字段。
 */
@Service
@RequiredArgsConstructor
public class AiRecognitionService {

    @Value("${meditag.ai.api-key:}") private String apiKey;
    @Value("${meditag.ai.endpoint:}") private String endpoint;

    private final RestTemplate restTemplate;

    /** 返回候选字段 map；真实实现会将 image/code 发给视觉模型并解析 JSON。 */
    public Map<String, Object> recognize(MultipartFile image, String code, String mode) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_KEY_NOT_CONFIGURED",
                    "AI key not configured on server");
        }
        if ("vision".equalsIgnoreCase(mode)) {
            // M1：视觉降级只回答「这大概是什么药」，绝不产出生产日期/效期/批次号。
            throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "NOT_IMPLEMENTED",
                    "vision recognition not implemented yet");
        }
        // TODO(server): 接入百炼 Qwen-VL/OCR，构造 multipart 请求、解析候选字段。
        // 返回结构须含 fields{field:{value,confidence}} 与 source=ai_candidate。
        throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "NOT_IMPLEMENTED",
                "AI recognition proxy not wired yet");
    }
}
