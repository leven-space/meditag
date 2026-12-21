package com.meditag.server.config;

import com.meditag.server.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * UI/UX 开发阶段开关（仅本地开发）：{@code meditag.dev.uiux-stage} / 环境变量 {@code MEDITAG_UIUX_STAGE}。
 * <p>
 * 开启后：网页端免登录（拦截器回退为默认管理员 + 默认家庭的预览会话），
 * 网页登录/注册与设备注册（配对码 / 配对）接口统一返回 {@code 403 FEATURE_DISABLED}。
 * 默认关闭；生产 / postgres 部署 profile 下禁止开启（启动即失败），避免把免登录带上线。
 */
@Component
public class UiUxStageGate {

    private static final Logger log = LoggerFactory.getLogger(UiUxStageGate.class);

    private final boolean enabled;

    public UiUxStageGate(@Value("${meditag.dev.uiux-stage:false}") boolean enabled,
                         Environment environment) {
        if (enabled) {
            boolean forbiddenProfile = Arrays.stream(environment.getActiveProfiles())
                    .anyMatch(p -> p.equalsIgnoreCase("prod")
                            || p.equalsIgnoreCase("production")
                            || p.equalsIgnoreCase("postgres"));
            if (forbiddenProfile) {
                throw new IllegalStateException(
                        "meditag.dev.uiux-stage 仅允许本地开发使用，禁止在 prod/production/postgres profile 下开启");
            }
            log.warn("UI/UX 开发阶段已开启：网页免登录（默认管理员），登录/注册与设备注册接口关闭；上线前必须关闭 MEDITAG_UIUX_STAGE");
        }
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    /** 阶段内关闭的功能：开启时抛 403 FEATURE_DISABLED，未开启时放行。 */
    public void reject(String feature) {
        if (enabled) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FEATURE_DISABLED",
                    "UI/UX 开发阶段已关闭" + feature);
        }
    }
}
