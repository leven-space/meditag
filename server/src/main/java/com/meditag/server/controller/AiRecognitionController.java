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

    /** 云端 AI 识别代理：上传照片或码数据，返回候选字段（须人工确认后落库）。 */
    @PostMapping("/recognize")
    public Map<String, Object> recognize(
            @RequestPart(required = false) MultipartFile image,
            @RequestParam(required = false) String code) {
        return service.recognize(image, code);
    }
}
