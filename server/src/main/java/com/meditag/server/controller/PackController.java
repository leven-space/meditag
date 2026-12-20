package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.*;
import com.meditag.server.service.PackService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/packs")
@RequiredArgsConstructor
public class PackController {

    private final PackService service;

    /** 追加实物板（再买同批时），一次事务。 */
    @PostMapping
    public List<PackWithTag> append(@Valid @RequestBody PackAppendRequest req) {
        return service.appendPacks(req, AuthContext.familyId());
    }

    /** 标记开封/用完（板级状态）。 */
    @PatchMapping("/{id}")
    public MedicinePack update(@PathVariable String id,
                               @Valid @RequestBody PackUpdateRequest req) {
        return service.updatePack(id, req, AuthContext.familyId());
    }
}
