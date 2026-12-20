package com.meditag.server.service;

import com.meditag.server.config.SecretCryptoService;
import com.meditag.server.config.SecretDefinitions;
import com.meditag.server.config.SecretDefinitions.SecretDefinition;
import com.meditag.server.domain.SystemSecret;
import com.meditag.server.dto.SecretView;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.SystemSecretRepository;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 密钥读写与解析：数据库密文优先，没有时回退环境变量。
 * 明文只在内存缓存与调用方使用，绝不写日志、不回显、不落库。
 */
@Service
public class SecretStore {

    private final SystemSecretRepository repository;
    private final SecretCryptoService crypto;
    private final Environment environment;
    private final Clock clock;
    private final Map<String, Optional<String>> cache = new ConcurrentHashMap<>();

    public SecretStore(SystemSecretRepository repository, SecretCryptoService crypto,
                       Environment environment, Clock clock) {
        this.repository = repository;
        this.crypto = crypto;
        this.environment = environment;
        this.clock = clock;
    }

    public Optional<String> resolve(String key) {
        SecretDefinition def = SecretDefinitions.require(key);
        return cache.computeIfAbsent(key, ignored -> load(def));
    }

    private Optional<String> load(SecretDefinition def) {
        Optional<SystemSecret> stored = repository.findById(def.key());
        if (stored.isPresent()) {
            return Optional.of(crypto.decrypt(stored.get().getCiphertext()));
        }
        String envValue = environment.getProperty(def.envVar());
        if (envValue != null && !envValue.isBlank()) {
            return Optional.of(envValue.trim());
        }
        return Optional.empty();
    }

    public List<SecretView> listViews() {
        return SecretDefinitions.ALL.stream().map(this::view).toList();
    }

    public SecretView view(String key) {
        return view(SecretDefinitions.require(key));
    }

    public SecretView view(SecretDefinition def) {
        Optional<SystemSecret> stored = repository.findById(def.key());
        if (stored.isPresent()) {
            SystemSecret secret = stored.get();
            return new SecretView(def.key(), def.label(), def.description(), def.envVar(),
                    true, secret.getMasked(), "database",
                    secret.getUpdatedAt(), secret.getUpdatedBy());
        }
        String envValue = environment.getProperty(def.envVar());
        if (envValue != null && !envValue.isBlank()) {
            return new SecretView(def.key(), def.label(), def.description(), def.envVar(),
                    true, MaskUtils.maskSecret(envValue), "environment", null, null);
        }
        return new SecretView(def.key(), def.label(), def.description(), def.envVar(),
                false, null, "none", null, null);
    }

    public boolean isDatabaseStored(String key) {
        return repository.existsById(key);
    }

    /** 供测试/运维清理内存中的明文缓存；正常读写会自动维护缓存。 */
    public void clearCache() {
        cache.clear();
    }

    public SecretView set(String key, String plaintext, String actorDisplay) {
        SecretDefinition def = SecretDefinitions.require(key);
        String value = plaintext == null ? "" : plaintext.trim();
        if (value.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "密钥值不能为空");
        }
        String ciphertext = crypto.encrypt(value);
        Instant now = clock.instant();
        repository.save(SystemSecret.builder()
                .secretKey(def.key())
                .ciphertext(ciphertext)
                .masked(MaskUtils.maskSecret(value))
                .updatedAt(now)
                .updatedBy(actorDisplay)
                .build());
        cache.put(def.key(), Optional.of(value));
        return view(def);
    }

    public SecretView delete(String key) {
        SecretDefinition def = SecretDefinitions.require(key);
        repository.findById(def.key()).ifPresent(repository::delete);
        cache.remove(def.key());
        return view(def);
    }
}
