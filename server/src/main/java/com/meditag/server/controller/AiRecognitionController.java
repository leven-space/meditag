package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.dto.AiRecognitionResponse;
import com.meditag.server.service.AiRecognitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiRecognitionController {

    private final AiRecognitionService service;

    /**
     * 云端 AI 识别代理：上传一张或多张药盒照片/码数据，返回候选字段（须人工确认后落库）。
     * images 可重复传多张，image 兼容旧版单图；code 可单独使用。
     */
    @PostMapping("/recognize")
    public AiRecognitionResponse recognize(
            @RequestPart(required = false) MultipartFile image,
            @RequestPart(required = false) List<MultipartFile> images,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String mode) {
        if ("vision".equalsIgnoreCase(mode)) {
            // 视觉降级认药（M1 预留，MVP 不实现真实逻辑）
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED,
                    "vision mode reserved for M1");
        }
        return service.recognize(image, images, code, principalKey());
    }

    /** 限流身份键：设备按设备 id，登录用户按用户 id；不参与上游请求内容。 */
    private String principalKey() {
        AuthContext.Principal principal = AuthContext.current();
        if (principal.deviceId() != null) {
            return "device:" + principal.deviceId();
        }
        if (principal.userId() != null) {
            return "user:" + principal.userId();
        }
        return "anonymous";
    }
}
