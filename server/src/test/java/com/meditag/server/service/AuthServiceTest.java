package com.meditag.server.service;

import com.meditag.server.auth.TokenCodec;
import com.meditag.server.domain.AuthSession;
import com.meditag.server.dto.*;
import com.meditag.server.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/** 账号闭环：手机号 + 验证码注册/登录、会话刷新、一人多家庭切换。 */
@SpringBootTest(properties = "meditag.sms.expose-code=true")
class AuthServiceTest {

    @Autowired
    private AuthService authService;
    @Autowired
    private SmsCodeService smsCodeService;
    @Autowired
    private FamilyService familyService;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private FamilyRepository familyRepository;
    @Autowired
    private FamilyMemberRepository memberRepository;
    @Autowired
    private AuthSessionRepository sessionRepository;
    @Autowired
    private SmsCodeRepository smsCodeRepository;

    @BeforeEach
    void clean() {
        sessionRepository.deleteAll();
        memberRepository.deleteAll();
        familyRepository.deleteAll();
        userRepository.deleteAll();
        smsCodeRepository.deleteAll();
    }

    private String code(String phone, String scene) {
        return smsCodeService.send(phone, scene).debugCode();
    }

    private AuthResponse register(String phone) {
        return authService.register(
                new RegisterRequest(phone, code(phone, "register"), "小王", "我的家"), "test-agent");
    }

    @Test
    void register_creates_user_family_membership_and_session() {
        AuthResponse res = register("13800000001");

        assertEquals(1, userRepository.count());
        assertEquals("138****0001", res.user().phone());
        assertEquals(1, res.families().size());
        assertEquals(res.families().get(0).id(), res.currentFamilyId());
        assertTrue(memberRepository.existsByFamilyIdAndUserId(
                res.currentFamilyId(), res.user().id()));
        assertNotNull(res.accessToken());
        assertNotNull(res.refreshToken());
    }

    @Test
    void register_rejects_duplicate_phone() {
        userRepository.save(com.meditag.server.domain.AppUser.builder()
                .id("u-dup").phone("13800000002").status("active").build());
        String c = smsCodeService.send("13800000002", "register").debugCode();

        ApiExceptionAssert.assertCode("PHONE_ALREADY_REGISTERED", () ->
                authService.register(
                        new RegisterRequest("13800000002", c, "重复", null), "test-agent"));
    }

    @Test
    void login_creates_new_session_for_existing_user() {
        register("13800000003");

        AuthResponse login = authService.login(
                new LoginRequest("13800000003", code("13800000003", "login")), "test-agent");

        assertNotNull(login.accessToken());
        assertEquals(2, sessionRepository.count());
        assertEquals(login.families().get(0).id(), login.currentFamilyId());
    }

    @Test
    void refresh_rotates_tokens() {
        AuthResponse res = register("13800000004");

        AuthResponse refreshed = authService.refresh(res.refreshToken(), "test-agent");

        assertNotEquals(res.accessToken(), refreshed.accessToken());
        assertNotEquals(res.refreshToken(), refreshed.refreshToken());
    }

    @Test
    void switch_family_updates_session_family() {
        AuthResponse res = register("13800000005");
        String userId = res.user().id();
        var second = familyService.create(userId, "父母家");

        AuthSession session = sessionRepository
                .findByAccessTokenHashAndRevokedAtIsNull(TokenCodec.sha256(res.accessToken()))
                .orElseThrow();
        MeResponse me = authService.switchFamily(userId, session.getId(), second.getId());

        assertEquals(second.getId(), me.currentFamilyId());
        assertEquals(second.getId(), sessionRepository.findById(session.getId())
                .orElseThrow().getCurrentFamilyId());
    }
}
