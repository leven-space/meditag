package com.meditag.server.controller;

import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.service.RecognitionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/recognitions")
@RequiredArgsConstructor
public class RecognitionController {

    private final RecognitionService service;

    @PostMapping
    public ResponseEntity<RecognitionLog> report(@Valid @RequestBody RecognitionRequest req) {
        return ResponseEntity.ok(service.save(req));
    }

    /**
     * 识别记录查询（网页日志页）：支持 deviceId / recognitionMode / 时间范围 / 分页。
     * 响应体为 RecognitionLog 数组（时间倒序），总条数放 X-Total-Count 头。
     */
    @GetMapping
    public ResponseEntity<List<RecognitionLog>> query(
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String recognitionMode,
            @RequestParam(required = false) Long from,
            @RequestParam(required = false) Long to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Page<RecognitionLog> result = service.query(deviceId, recognitionMode, from, to, page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .body(result.getContent());
    }
}
