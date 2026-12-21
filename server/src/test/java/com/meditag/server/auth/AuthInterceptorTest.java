package com.meditag.server.auth;

import com.meditag.server.config.UiUxStageGate;
import com.meditag.server.domain.AppUser;
import com.meditag.server.domain.AuthSession;
import com.meditag.server.domain.Device;
import com.meditag.server.domain.FamilyMember;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AppUserRepository;
import com.meditag.server.repository.AuthSessionRepository;
import com.meditag.server.repository.DeviceRepository;
import com.meditag.server.repository.FamilyMemberRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** 认证拦截：公开路径放行、缺凭证 401、设备越权 403、两类身份写入上下文、UI/UX 阶段免登录回退。 */
@ExtendWith(MockitoExtension.class)
class AuthInterceptorTest {

    @Mock
    private AuthSessionRepository sessionRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private FamilyMemberRepository familyMemberRepository;
    @Mock
    private AppUserRepository userRepository;
    @Mock
    private UiUxStageGate uiUxStageGate;

    private AuthInterceptor interceptor;
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-20T00:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        interceptor = new AuthInterceptor(sessionRepository, deviceRepository,
                familyMemberRepository, userRepository, uiUxStageGate, clock);
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private MockHttpServletRequest request(String method, String path, String bearer) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        if (bearer != null) {
            request.addHeader("Authorization", "Bearer " + bearer);
        }
        return request;
    }

    @Test
    void public_path_passes_without_token() {
        assertTrue(interceptor.preHandle(request("POST", "/api/v1/auth/login", null),
                new MockHttpServletResponse(), new Object()));
    }

    @Test
    void missing_token_is_401() {
        ApiException ex = assertThrows(ApiException.class, () -> interceptor.preHandle(
                request("GET", "/api/v1/resolve", null),
                new MockHttpServletResponse(), new Object()));
        assertEquals("UNAUTHORIZED", ex.getCode());
    }

    @Test
    void valid_user_session_sets_current_family() {
        when(sessionRepository.findByAccessTokenHashAndRevokedAtIsNull(
                TokenCodec.sha256("access-1"))).thenReturn(Optional.of(AuthSession.builder()
                .id("s1").userId("u1").currentFamilyId("fam-1")
                .accessExpiresAt(clock.instant().plusSeconds(3600)).build()));

        assertTrue(interceptor.preHandle(request("GET", "/api/v1/medicines", "access-1"),
                new MockHttpServletResponse(), new Object()));
        assertEquals("fam-1", AuthContext.familyId());
        assertEquals(AuthContext.Type.USER, AuthContext.current().type());
    }

    @Test
    void device_token_can_resolve_but_not_manage() {
        when(deviceRepository.findByTokenHashAndStatus(TokenCodec.sha256("device-1"), "active"))
                .thenReturn(Optional.of(Device.builder()
                        .id("d1").familyId("fam-1").status("active")
                        .lastSeenAt(clock.instant()).build()));

        assertTrue(interceptor.preHandle(request("GET", "/api/v1/resolve", "device-1"),
                new MockHttpServletResponse(), new Object()));
        assertEquals(AuthContext.Type.DEVICE, AuthContext.current().type());
        assertEquals("fam-1", AuthContext.familyId());

        AuthContext.clear();
        ApiException ex = assertThrows(ApiException.class, () -> interceptor.preHandle(
                request("GET", "/api/v1/medicines", "device-1"),
                new MockHttpServletResponse(), new Object()));
        assertEquals("FORBIDDEN", ex.getCode());
    }

    @Test
    void device_token_cannot_mark_pack_opened() {
        when(deviceRepository.findByTokenHashAndStatus(TokenCodec.sha256("device-2"), "active"))
                .thenReturn(Optional.of(Device.builder()
                        .id("d2").familyId("fam-1").status("active").build()));

        ApiException ex = assertThrows(ApiException.class, () -> interceptor.preHandle(
                request("PATCH", "/api/v1/packs/p1", "device-2"),
                new MockHttpServletResponse(), new Object()));
        assertEquals("FORBIDDEN", ex.getCode());
    }

    @Test
    void uiux_stage_falls_back_to_default_admin_without_token() {
        when(uiUxStageGate.enabled()).thenReturn(true);
        when(userRepository.findFirstByAdminTrue()).thenReturn(Optional.of(AppUser.builder()
                .id("admin-1").phone("13800000000").nickname("管理员")
                .status("active").admin(true).build()));
        when(familyMemberRepository.findByUserIdOrderByJoinedAtAsc("admin-1"))
                .thenReturn(List.of(FamilyMember.builder()
                        .id("m1").familyId("fam-default").userId("admin-1").build()));
        when(sessionRepository.save(any(AuthSession.class))).thenAnswer(inv -> inv.getArgument(0));

        assertTrue(interceptor.preHandle(request("GET", "/api/v1/medicines", null),
                new MockHttpServletResponse(), new Object()));
        assertEquals(AuthContext.Type.USER, AuthContext.current().type());
        assertEquals("admin-1", AuthContext.userId());
        assertEquals("fam-default", AuthContext.familyId());
    }

    @Test
    void uiux_stage_keeps_explicit_device_token_identity() {
        when(deviceRepository.findByTokenHashAndStatus(TokenCodec.sha256("device-3"), "active"))
                .thenReturn(Optional.of(Device.builder()
                        .id("d3").familyId("fam-1").status("active")
                        .lastSeenAt(clock.instant()).build()));

        assertTrue(interceptor.preHandle(request("GET", "/api/v1/resolve", "device-3"),
                new MockHttpServletResponse(), new Object()));
        assertEquals(AuthContext.Type.DEVICE, AuthContext.current().type());
        assertEquals("fam-1", AuthContext.familyId());
    }
}
