package com.meditag.server.config;

import com.meditag.server.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** AES-GCM：明文不落密文、随机 IV、主密钥错误/缺失时明确失败。 */
class AesGcmCipherTest {

    private static final String MASTER_KEY = "unit-test-master-key-0123456789";

    @Test
    void encryptsAndDecryptsWithoutLeakingPlaintext() {
        AesGcmCipher cipher = new AesGcmCipher(MASTER_KEY);
        String plaintext = "sk-1234567890abcdef";

        String ciphertext = cipher.encrypt(plaintext);

        assertTrue(ciphertext.startsWith("v1:"));
        assertFalse(ciphertext.contains(plaintext));
        assertNotEquals(plaintext, ciphertext);
        assertEquals(plaintext, cipher.decrypt(ciphertext));
    }

    @Test
    void usesFreshIvForSamePlaintext() {
        AesGcmCipher cipher = new AesGcmCipher(MASTER_KEY);

        String first = cipher.encrypt("same-secret-value");
        String second = cipher.encrypt("same-secret-value");

        assertNotEquals(first, second);
        assertEquals("same-secret-value", cipher.decrypt(first));
        assertEquals("same-secret-value", cipher.decrypt(second));
    }

    @Test
    void wrongMasterKeyCannotDecrypt() {
        String ciphertext = new AesGcmCipher(MASTER_KEY).encrypt("sk-secret");
        AesGcmCipher wrong = new AesGcmCipher("another-master-key-0123456789");

        assertThrows(IllegalArgumentException.class, () -> wrong.decrypt(ciphertext));
    }

    @Test
    void rejectsMalformedCiphertext() {
        AesGcmCipher cipher = new AesGcmCipher(MASTER_KEY);

        assertThrows(IllegalArgumentException.class, () -> cipher.decrypt("plaintext"));
        assertThrows(IllegalArgumentException.class, () -> cipher.decrypt("v1:not-base64"));
    }

    @Test
    void cryptoServiceRequiresMasterKey() {
        SecretCryptoService missing = new SecretCryptoService("");
        assertFalse(missing.configured());
        ApiException ex = assertThrows(ApiException.class, () -> missing.encrypt("sk-secret"));
        assertEquals("MASTER_KEY_MISSING", ex.getCode());

        SecretCryptoService configured = new SecretCryptoService(MASTER_KEY);
        String encrypted = configured.encrypt("sk-secret");
        assertEquals("sk-secret", configured.decrypt(encrypted));
    }

    @Test
    void cryptoServiceReportsDecryptFailureWithoutDetails() {
        String encrypted = new SecretCryptoService(MASTER_KEY).encrypt("sk-secret");
        SecretCryptoService other = new SecretCryptoService("wrong-master-key-0123456789");

        ApiException ex = assertThrows(ApiException.class, () -> other.decrypt(encrypted));
        assertEquals("SECRET_DECRYPT_FAILED", ex.getCode());
        assertFalse(ex.getMessage().contains("sk-secret"));
    }
}
