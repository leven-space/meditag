package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.config.UiUxStageGate;
import com.meditag.server.dto.*;
import com.meditag.server.service.DeviceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 设备配对与设备管理：配对码由登录用户生成，设备凭码换长期令牌。 */
@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceService service;
    private final UiUxStageGate stageGate;

    @PostMapping("/pairing-codes")
    public PairingCodeResponse createPairingCode() {
        stageGate.reject("设备注册");
        return service.createPairingCode(AuthContext.familyId(), AuthContext.userId());
    }

    /** 匿名接口：设备凭 6 位配对码换取长期令牌（仅此一次明文返回）。 */
    @PostMapping("/pair")
    public PairDeviceResponse pair(@Valid @RequestBody PairDeviceRequest req,
                                   HttpServletRequest request) {
        stageGate.reject("设备注册");
        return service.pair(req, request.getRemoteAddr());
    }

    @GetMapping
    public List<DeviceView> list() {
        return service.list(AuthContext.familyId());
    }

    @PatchMapping("/{id}")
    public DeviceView rename(@PathVariable String id,
                             @Valid @RequestBody RenameDeviceRequest req) {
        return service.rename(AuthContext.familyId(), id, req.name());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable String id) {
        service.revoke(AuthContext.familyId(), id);
    }
}
