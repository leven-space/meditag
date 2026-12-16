package com.meditag.server.controller;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.PackAppendRequest;
import com.meditag.server.dto.PackStatusRequest;
import com.meditag.server.dto.PackWithTag;
import com.meditag.server.service.PackService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/packs")
@RequiredArgsConstructor
public class PackController {

    private final PackService service;

    /** 追加实物板（再买同批时）。 */
    @PostMapping
    public ResponseEntity<PackWithTag> append(@Valid @RequestBody PackAppendRequest req) {
        return ResponseEntity.ok(service.append(req));
    }

    /** 标记开封 / 用完。 */
    @PatchMapping("/{id}")
    public ResponseEntity<MedicinePack> updateStatus(@PathVariable String id,
                                                     @Valid @RequestBody PackStatusRequest req) {
        return ResponseEntity.ok(service.updateStatus(id, req));
    }
}
