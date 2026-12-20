package com.meditag.server.auth;

import com.meditag.server.domain.AppUser;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AppUserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** 配置中心访问控制：仅 admin 登录用户放行，普通用户与设备一律 403。 */
@ExtendWith(MockitoExtension.class)
class AdminInterceptorTest {

    @Mock
    private AppUserRepository userRepository;

    private AdminInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new AdminInterceptor(userRepository);
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/config");
        request.setRequestURI("/api/v1/admin/config");
        return request;
    }

    @Test
    void adminUserIsAllowed() {
        AuthContext.set(new AuthContext.Principal(AuthContext.Type.USER, "u-admin", null, null, "s1"));
        when(userRepository.findById("u-admin")).thenReturn(Optional.of(
                AppUser.builder().id("u-admin").phone("13800000000").admin(true).build()));

        assertTrue(interceptor.preHandle(request(), new MockHttpServletResponse(), new Object()));
    }

    @Test
    void normalUserIsForbidden() {
        AuthContext.set(new AuthContext.Principal(AuthContext.Type.USER, "u-normal", null, null, "s2"));
        when(userRepository.findById("u-normal")).thenReturn(Optional.of(
                AppUser.builder().id("u-normal").phone("13900000000").admin(false).build()));

        ApiException ex = assertThrows(ApiException.class,
                () -> interceptor.preHandle(request(), new MockHttpServletResponse(), new Object()));
        assertEquals("FORBIDDEN", ex.getCode());
        assertEquals(403, ex.getStatus().value());
    }

    @Test
    void deviceIsForbidden() {
        AuthContext.set(new AuthContext.Principal(AuthContext.Type.DEVICE, null, "d1", "fam-1", null));

        ApiException ex = assertThrows(ApiException.class,
                () -> interceptor.preHandle(request(), new MockHttpServletResponse(), new Object()));
        assertEquals("FORBIDDEN", ex.getCode());
    }
}
