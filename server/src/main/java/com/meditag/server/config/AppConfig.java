package com.meditag.server.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import okhttp3.OkHttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.util.concurrent.TimeUnit;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AppConfig {

    /** 普通外部调用：短超时，避免网络异常拖垮请求线程。 */
    @Bean
    @Primary
    public OkHttpClient okHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    /** AI/视觉/TTS 长耗时调用专用 client：与普通请求隔离，超时更宽松。 */
    @Bean
    @Qualifier("aiOkHttpClient")
    public OkHttpClient aiOkHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(75, TimeUnit.SECONDS)
                .build();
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
