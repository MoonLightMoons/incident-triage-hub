package com.g01.incident.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 敏感配置可逆加解密组件（AES-256-GCM），用于保护落库的外部模型 API Key 等可逆凭据。
 *
 * <p>密钥优先取自独立环境变量 {@code AI_KEY_SECRET}；未单独配置时从外置密钥 {@code app.jwt.secret}
 * 经 SHA-256 派生 256 位对称密钥。存储格式：{@code enc:v1:<Base64(12B IV + 密文 + 16B GCM Tag)>}。
 */
@Component
public class SecretCipher {

    private static final Logger log = LoggerFactory.getLogger(SecretCipher.class);
    private static final String PREFIX = "enc:v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec secretKey;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(@Value("${AI_KEY_SECRET:}") String dedicatedSecret,
                        @Value("${app.jwt.secret:}") String jwtSecret) {
        String source = (dedicatedSecret != null && !dedicatedSecret.isBlank())
                ? dedicatedSecret.strip()
                : (jwtSecret == null ? "" : jwtSecret.strip());
        this.secretKey = deriveKey(source);
    }

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return "";
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer combined = ByteBuffer.allocate(IV_LENGTH + ciphertext.length);
            combined.put(iv);
            combined.put(ciphertext);
            return PREFIX + Base64.getEncoder().encodeToString(combined.array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("敏感配置加密失败", ex);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!isEncrypted(stored)) {
            // 向后兼容历史未加密的明文记录，下次保存将自动升级为密文
            return stored;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (raw.length <= IV_LENGTH + (TAG_BITS / 8)) {
                log.warn("密文格式不完整，已忽略该凭据");
                return "";
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(raw, 0, iv, 0, IV_LENGTH);
            byte[] ciphertext = new byte[raw.length - IV_LENGTH];
            System.arraycopy(raw, IV_LENGTH, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.warn("敏感配置解密失败（可能因主密钥已变更），请重新在页面配置模型密钥");
            return "";
        }
    }

    private static SecretKeySpec deriveKey(String seed) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(("incident-triage-hub:llm-api-key:" + seed).getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("JDK 缺少 SHA-256 算法", ex);
        }
    }
}
