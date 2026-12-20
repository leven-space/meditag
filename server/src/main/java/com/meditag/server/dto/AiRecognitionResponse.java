package com.meditag.server.dto;

import java.util.Map;

/**
 * AI 识别候选响应：fields 为字段名 → 候选值 + 置信度。
 * 一律标 source=ai_candidate，设备须人工确认后才能落库；回带模型名与提示词版本便于追溯。
 */
public record AiRecognitionResponse(
        Map<String, CandidateField> fields,
        String source,
        String mode,
        String model,
        String promptVersion,
        int imageCount
) {
    public record CandidateField(String value, Double confidence) {
    }
}
