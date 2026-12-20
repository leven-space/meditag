package com.meditag.server.auth;

import com.meditag.server.domain.AppUser;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 配置中心访问控制：只有 app_user.is_admin=true 的登录用户可访问，设备与其他用户一律 403。 */
@Component
@RequiredArgsConstructor
public class AdminInterceptor implements HandlerInterceptor {

    private final AppUserRepository userRepository;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        AuthContext.Principal principal = AuthContext.principalOrNull();
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "请先登录");
        }
        if (principal.isDevice() || principal.userId() == null) {
            throw forbidden();
        }
        boolean admin = userRepository.findById(principal.userId())
                .map(AppUser::isAdmin)
                .orElse(false);
        if (!admin) {
            throw forbidden();
        }
        return true;
    }

    private ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "仅管理员可访问配置中心");
    }
}
