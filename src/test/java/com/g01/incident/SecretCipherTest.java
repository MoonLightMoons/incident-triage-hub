package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.security.SecretCipher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

    @Test
    @DisplayName("AES-256-GCM 加解密往返一致，且相同明文每次生成不同随机密文")
    void encryptAndDecryptRoundTrip() {
        SecretCipher cipher = new SecretCipher("custom-ai-secret-2026", "fallback-jwt");
        String plain = "sk-live-9f8e7d6c5b4a3210abcdef";

        String enc1 = cipher.encrypt(plain);
        String enc2 = cipher.encrypt(plain);

        assertTrue(cipher.isEncrypted(enc1));
        assertTrue(cipher.isEncrypted(enc2));
        assertNotEquals(enc1, enc2);
        assertFalse(enc1.contains(plain));
        assertEquals(plain, cipher.decrypt(enc1));
        assertEquals(plain, cipher.decrypt(enc2));
    }

    @Test
    @DisplayName("兼容历史明文记录，且支持从 JWT 密钥派生")
    void backwardCompatibleWithLegacyPlaintext() {
        SecretCipher cipher = new SecretCipher("", "dev-jwt-secret-base64");
        assertEquals("sk-legacy-plain", cipher.decrypt("sk-legacy-plain"));
        assertEquals("", cipher.encrypt(""));
        assertEquals("", cipher.decrypt(""));
    }

    @Test
    @DisplayName("密文篡改或主密钥变更时安全返回空串不崩溃")
    void returnsEmptyOnTamperedOrWrongKey() {
        SecretCipher writer = new SecretCipher("key-A", "");
        SecretCipher reader = new SecretCipher("key-B", "");

        String enc = writer.encrypt("sk-secret-value");
        assertEquals("", reader.decrypt(enc));
        assertEquals("", writer.decrypt(enc.substring(0, enc.length() - 2) + "AA"));
    }

    @Test
    @DisplayName("最长 255 字符密钥加密后仍远小于数据库 VARCHAR(1024) 限制")
    void maxLengthKeyFitsColumn() {
        SecretCipher cipher = new SecretCipher("key", "");
        String longKey = "k".repeat(255);
        String enc = cipher.encrypt(longKey);
        assertTrue(enc.length() < 1024);
        assertEquals(longKey, cipher.decrypt(enc));
    }
}
