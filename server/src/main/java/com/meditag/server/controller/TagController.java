package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.TagBindRequest;
import com.meditag.server.service.TagService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tags")
@RequiredArgsConstructor
public class TagController {

    private final TagService service;

    /** 绑定/重绑标签 UID → packId（写坏重贴时）。 */
    @PostMapping("/bind")
    public NfcTag bind(@Valid @RequestBody TagBindRequest req) {
        return service.bind(req, AuthContext.familyId());
    }

    /** 视觉建档回填标签（M1 预留，MVP 返回 501）。 */
    @PostMapping("/backfill")
    public ResponseEntity<Void> backfill() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
