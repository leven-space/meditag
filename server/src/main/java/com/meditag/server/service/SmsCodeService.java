package com.meditag.server.service;

import com.meditag.server.auth.TokenCodec;
import com.meditag.server.domain.SmsCode;
import com.meditag.server.dto.SmsCodeResponse;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.SmsCodeRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * 短信验证码：5 分钟有效、一次性、错误 5 次作废。
 * 未接真实短信通道时以日志模拟；固定验证码开关/码值实时读取配置中心（热生效）；
 * 仅当环境变量显式开启 expose-code 时把验证码回给调用方（生产必须关闭）。
 */
@Service
@RequiredArgsConstructor
public class SmsCodeService {

    private static final Logger log = LoggerFactory.getLogger(SmsCodeService.class);
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final Duration RESEND_INTERVAL = Duration.ofSeconds(60);
    private static final int MAX_ATTEMPTS = 5;

    private final SmsCodeRepository repository;
    private final Clock clock;
    private final RuntimeConfigService runtimeConfig;

    @Transactional
    public SmsCodeResponse send(String phone, String scene) {
        Instant now = clock.instant();
        repository.findFirstByPhoneAndSceneOrderByCreatedAtDesc(phone, scene).ifPresent(last -> {
            if (last.getCreatedAt() != null
                    && last.getCreatedAt().isAfter(now.minus(RESEND_INTERVAL))) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "SMS_TOO_FREQUENT",
                        "验证码发得太频繁了，请稍后再试");
            }
        });

        boolean fixedCodeEnabled = runtimeConfig.smsFixedCodeEnabled();
        String fixedCode = runtimeConfig.smsFixedCode();
        String code = fixedCodeEnabled && fixedCode != null && fixedCode.matches("\\d{6}")
                ? fixedCode
                : TokenCodec.newNumericCode();
        repository.save(SmsCode.builder()
                .id(UUID.randomUUID().toString())
                .phone(phone)
                .codeHash(TokenCodec.sha256(phone + ":" + scene + ":" + code))
                .scene(scene)
                .createdAt(now)
                .expiresAt(now.plus(TTL))
                .attempts(0)
                .build());

        log.info("短信验证码已生成 phone={} scene={}（模拟通道，未真实发送；固定码模式={}）",
                mask(phone), scene, fixedCodeEnabled);
        return new SmsCodeResponse(true, TTL.getSeconds(), runtimeConfig.smsExposeCode() ? code : null);
    }

    /** 校验并消费验证码；失败抛出 400 INVALID_SMS_CODE。 */
    @Transactional
    public void verify(String phone, String scene, String code) {
        Instant now = clock.instant();
        SmsCode latest = repository
                .findFirstByPhoneAndSceneAndUsedAtIsNullOrderByCreatedAtDesc(phone, scene)
                .orElseThrow(this::invalid);
        if (latest.getExpiresAt() == null || latest.getExpiresAt().isBefore(now)
                || latest.getAttempts() >= MAX_ATTEMPTS) {
            throw invalid();
        }
        String expected = TokenCodec.sha256(phone + ":" + scene + ":" + code);
        if (!expected.equals(latest.getCodeHash())) {
            latest.setAttempts(latest.getAttempts() + 1);
            repository.save(latest);
            throw invalid();
        }
        latest.setUsedAt(now);
        repository.save(latest);
    }

    private ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SMS_CODE", "验证码错误或已过期");
    }

    private String mask(String phone) {
        if (phone == null || phone.length() != 11) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    /** 测试用：读取最近一条验证码（生产不可用）。 */
    Optional<SmsCode> findLatest(String phone, String scene) {
        return repository.findFirstByPhoneAndSceneOrderByCreatedAtDesc(phone, scene);
    }
}
