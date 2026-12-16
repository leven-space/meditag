package com.meditag.server.controller;

import com.meditag.server.service.AiRecognitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiRecognitionController {

    private final AiRecognitionService service;

    /**
     * 云端 AI 识别代理：上传照片或码数据，返回候选字段（须人工确认后落库）。
     * mode 缺省 label（码/包装）；mode=vision 为 M1 视觉降级认药，本版 501。
     */
    @PostMapping("/recognize")
    public Map<String, Object> recognize(
            @RequestPart(required = false) MultipartFile image,
            @RequestParam(required = false) String code,
            @RequestParam(required = false, defaultValue = "label") String mode) {
        return service.recognize(image, code, mode);
    }
}
