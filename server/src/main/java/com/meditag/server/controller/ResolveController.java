package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.exception.ApiException;
import com.meditag.server.service.ResolveService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ResolveController {

    private final ResolveService service;

    /** 碰一碰核心：UID → Pack → Medicine 详情 + 过期判断，一次返回；未绑定 404。 */
    @GetMapping("/resolve")
    public ResolveResponse resolve(@RequestParam String uid) {
        return service.resolveByUid(uid, AuthContext.familyId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TAG_NOT_FOUND",
                        "未找到该标签绑定的药品: " + uid));
    }
}
