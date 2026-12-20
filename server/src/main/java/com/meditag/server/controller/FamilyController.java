package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.domain.Family;
import com.meditag.server.dto.CreateFamilyRequest;
import com.meditag.server.dto.FamilyView;
import com.meditag.server.dto.MeResponse;
import com.meditag.server.service.AuthService;
import com.meditag.server.service.FamilyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 家庭：一人可属多个家庭，登录后切换当前家庭。 */
@RestController
@RequestMapping("/api/v1/families")
@RequiredArgsConstructor
public class FamilyController {

    private final FamilyService familyService;
    private final AuthService authService;

    @GetMapping
    public List<FamilyView> list() {
        return familyService.listForUser(AuthContext.userId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FamilyView create(@Valid @RequestBody CreateFamilyRequest req) {
        String userId = AuthContext.userId();
        Family family = familyService.create(userId, req.name());
        authService.switchFamily(userId, AuthContext.sessionId(), family.getId());
        return FamilyView.of(family);
    }

    @GetMapping("/{id}")
    public FamilyView get(@PathVariable String id) {
        return FamilyView.of(familyService.requireFamily(AuthContext.userId(), id));
    }

    @PostMapping("/{id}/switch")
    public MeResponse switchFamily(@PathVariable String id) {
        return authService.switchFamily(AuthContext.userId(), AuthContext.sessionId(), id);
    }
}
