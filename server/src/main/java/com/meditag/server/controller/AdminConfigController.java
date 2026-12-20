package com.meditag.server.controller;

import com.meditag.server.dto.*;
import com.meditag.server.service.AdminConfigService;
import com.meditag.server.service.SecretConnectivityTester;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 管理后台配置中心：仅管理员可访问（AdminInterceptor 已做 403 拦截）。 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminConfigController {

    private final AdminConfigService adminConfigService;
    private final SecretConnectivityTester connectivityTester;

    @GetMapping("/config")
    public AdminConfigResponse config() {
        return adminConfigService.snapshot();
    }

    @PutMapping("/config/{key}")
    public ConfigItemView updateConfig(@PathVariable String key,
                                       @Valid @RequestBody UpdateConfigRequest request) {
        return adminConfigService.updateConfig(key, request.value());
    }

    @PutMapping("/secrets/{key}")
    public SecretView setSecret(@PathVariable String key,
                                @Valid @RequestBody SetSecretRequest request) {
        return adminConfigService.setSecret(key, request.value());
    }

    @DeleteMapping("/secrets/{key}")
    public SecretView deleteSecret(@PathVariable String key) {
        return adminConfigService.deleteSecret(key);
    }

    @PostMapping("/secrets/{key}/test")
    public SecretTestResponse testSecret(@PathVariable String key) {
        return connectivityTester.test(key);
    }

    @GetMapping("/audit")
    public List<AuditLogView> audit(@RequestParam(defaultValue = "50") int limit) {
        return adminConfigService.recentAudit(limit);
    }
}
