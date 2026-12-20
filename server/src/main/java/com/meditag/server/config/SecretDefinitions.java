package com.meditag.server.config;

import com.meditag.server.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.List;

/** 配置中心支持的密钥槽位：envVar 仅作旧部署兜底，数据库密文优先。 */
public final class SecretDefinitions {

    public record SecretDefinition(String key, String label, String description, String envVar) {
    }

    public static final String DASHSCOPE_API_KEY = "dashscope-api-key";

    public static final SecretDefinition DASHSCOPE = new SecretDefinition(
            DASHSCOPE_API_KEY,
            "DashScope API Key",
            "百炼（DashScope）AI 识别与语音合成密钥；加密落库，界面只显示掩码",
            "DASHSCOPE_API_KEY");

    public static final List<SecretDefinition> ALL = List.of(DASHSCOPE);

    private SecretDefinitions() {
    }

    public static SecretDefinition require(String key) {
        return ALL.stream()
                .filter(def -> def.key().equals(key))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "未知的密钥名称"));
    }
}
