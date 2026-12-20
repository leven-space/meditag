package com.meditag.server.config;

import com.meditag.server.service.RuntimeConfigService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

/** 动态 CORS：每次请求读取配置中心允许来源，修改后立即生效。 */
public class DynamicCorsConfigurationSource implements CorsConfigurationSource {

    private final RuntimeConfigService runtimeConfig;

    public DynamicCorsConfigurationSource(RuntimeConfigService runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
    }

    @Override
    public CorsConfiguration getCorsConfiguration(HttpServletRequest request) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(runtimeConfig.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        return config;
    }
}
