package com.meditag.server.controller;

import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.TagBindRequest;
import com.meditag.server.service.PackService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tags")
@RequiredArgsConstructor
public class TagController {

    private final PackService service;

    /** 绑定 / 重绑标签 UID → packId（写坏重贴时）。 */
    @PostMapping("/bind")
    public ResponseEntity<NfcTag> bind(@Valid @RequestBody TagBindRequest req) {
        return ResponseEntity.ok(service.bind(req));
    }
}
