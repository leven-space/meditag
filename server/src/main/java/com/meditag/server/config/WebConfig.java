package com.meditag.server.config;

import com.meditag.server.auth.AdminInterceptor;
import com.meditag.server.auth.AuthInterceptor;
import com.meditag.server.service.RuntimeConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** MVC 配置：/api/** 先认证，/api/v1/admin/** 再校验管理员；CORS 走动态配置源。 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final AdminInterceptor adminInterceptor;
    private final RuntimeConfigService runtimeConfig;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor).addPathPatterns("/api/**");
        registry.addInterceptor(adminInterceptor).addPathPatterns("/api/v1/admin/**");
    }

    /** 允许来源可在配置中心热改，因此用 Filter + 动态 CorsConfigurationSource 而非启动期静态映射。 */
    @Bean
    public CorsFilter corsFilter() {
        CorsConfigurationSource source = new DynamicCorsConfigurationSource(runtimeConfig);
        return new CorsFilter(source);
    }
}
