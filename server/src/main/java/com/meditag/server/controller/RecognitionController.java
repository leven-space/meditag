package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.service.RecognitionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recognitions")
@RequiredArgsConstructor
public class RecognitionController {

    private final RecognitionService service;

    @PostMapping
    public ResponseEntity<RecognitionLog> report(@Valid @RequestBody RecognitionRequest req) {
        return ResponseEntity.ok(service.save(req, AuthContext.familyId(), AuthContext.deviceId()));
    }
}
