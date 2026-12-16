package com.meditag.server.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;

@Configuration
public class AppConfig {

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    /** 统一时钟：服务端过期判断与时间戳便于测试注入固定时钟。 */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public OpenAPI meditagOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("MediTag Server API")
                .version("v1")
                .description("家庭药箱 Agent · 设备上报 / 查询 / 云端 AI 识别代理"));
    }
}
