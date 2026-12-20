package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.dto.StatsResponse;
import com.meditag.server.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /** 概览：当前家庭批次数（总数/临期/过期）+ 实物板数。 */
    @GetMapping("/stats")
    public StatsResponse stats() {
        return statsService.stats(AuthContext.familyId());
    }

    /** 云端权威查询：未来服务器对接 NMPA/医保，MVP 返回 501。 */
    @GetMapping("/drug-lookup")
    public ResponseEntity<Void> drugLookup(@RequestParam(required = false) String code) {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
