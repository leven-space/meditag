package com.meditag.server.config;

import com.meditag.server.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 主密钥只来自环境变量 MEDTAG_MASTER_KEY（meditag.security.master-key）。
 * 未配置时不允许写/解密密文；明文与主密钥均不写日志。
 */
@Service
public class SecretCryptoService {

    private static final Logger log = LoggerFactory.getLogger(SecretCryptoService.class);

    private final AesGcmCipher cipher;

    public SecretCryptoService(@Value("${meditag.security.master-key:}") String masterKey) {
        if (masterKey == null || masterKey.isBlank()) {
            this.cipher = null;
            log.warn("未配置主密钥 MEDITAG_MASTER_KEY：配置中心的密钥录入与解密暂不可用");
        } else {
            if (masterKey.length() < 16) {
                log.warn("主密钥长度少于 16 个字符，建议使用更长的随机串");
            }
            this.cipher = new AesGcmCipher(masterKey);
        }
    }

    public boolean configured() {
        return cipher != null;
    }

    public String encrypt(String plaintext) {
        if (cipher == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MASTER_KEY_MISSING",
                    "服务端未配置主密钥 MEDITAG_MASTER_KEY，无法保存密钥");
        }
        return cipher.encrypt(plaintext);
    }

    public String decrypt(String stored) {
        if (cipher == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MASTER_KEY_MISSING",
                    "服务端未配置主密钥 MEDITAG_MASTER_KEY，无法读取密钥");
        }
        try {
            return cipher.decrypt(stored);
        } catch (IllegalArgumentException e) {
            log.error("密钥密文解密失败，请检查 MEDTAG_MASTER_KEY 是否与写入时一致");
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SECRET_DECRYPT_FAILED",
                    "密钥解密失败，请检查主密钥配置");
        }
    }
}
