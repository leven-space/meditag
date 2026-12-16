package com.meditag.server.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

/**
 * 云端 AI 识别代理：设备上传照片/码数据 → 后台调百炼视觉模型 → 返回候选字段。
 * AI Key 只在此处通过环境变量使用，绝不返回给设备、不写日志。
 * MVP 为骨架：未配置 Key 时返回 503；配置后接入真实模型调用。
 */
@Service
@RequiredArgsConstructor
public class AiRecognitionService {

    @Value("${meditag.ai.api-key:}") private String apiKey;
    @Value("${meditag.ai.endpoint:}") private String endpoint;

    private final RestTemplate restTemplate;

    /** 返回候选字段 map；真实实现会将 image/code 发给视觉模型并解析 JSON。 */
    public Map<String, Object> recognize(MultipartFile image, String code) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "AI key not configured on server");
        }
        // TODO(server): 接入百炼 Qwen-VL/OCR，构造 multipart 请求、解析候选字段。
        // 返回结构须含 fields{field:{value,confidence}} 与 source=ai_candidate。
        throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED,
                "AI recognition proxy not wired yet");
    }
}
