package com.meditag.server.controller;

import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.service.ResolveService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 碰一碰：一次请求完成 UID → 板 → 药品 + 过期判断。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ResolveController {

    private final ResolveService service;

    @GetMapping("/resolve")
    public ResolveResponse resolve(@RequestParam(required = false) String uid) {
        return service.resolve(uid);
    }
}
