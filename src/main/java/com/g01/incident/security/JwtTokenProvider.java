package com.g01.incident.security;

import com.g01.incident.common.enums.UserRole;
import com.g01.incident.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * JWT 签发与校验（jjwt 0.12.x API）。
 *
 * <p>载荷约定：subject = 用户主键；username / role 为签发快照；tv = 签发时刻的 token_version。
 * 拦截器会实时比对数据库中的 token_version，从而实现改密、停用后的令牌立即失效。
 */
@Component
public class JwtTokenProvider {

    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TOKEN_VERSION = "tv";
    private static final int MIN_KEY_BYTES = 32;

    private final SecretKey signingKey;
    private final Duration timeToLive;

    public JwtTokenProvider(JwtProperties properties) {
        byte[] rawKey;
        try {
            rawKey = Base64.getDecoder().decode(properties.getSecret().trim());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalStateException("JWT_SECRET 必须提供 Base64 编码的密钥，请通过环境变量注入");
        }
        if (rawKey.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET 解码后长度不足 " + MIN_KEY_BYTES + " 字节，当前为 " + rawKey.length + " 字节");
        }
        this.signingKey = Keys.hmacShaKeyFor(rawKey);
        long hours = properties.getExpireHours() > 0 ? properties.getExpireHours() : 8L;
        this.timeToLive = Duration.ofHours(hours);
    }

    public String createToken(Long userId, String username, UserRole role, int tokenVersion) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(CLAIM_USERNAME, username)
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_TOKEN_VERSION, tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(timeToLive)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * 校验签名与有效期并返回载荷；任何异常均视为认证失败。
     *
     * @throws JwtException 签名不合法、令牌被篡改或已过期
     */
    public Jws<Claims> parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token);
    }

    public long expireSeconds() {
        return timeToLive.toSeconds();
    }

    public String extractBearer(String authorizationHeader) {
        if (authorizationHeader == null) {
            return null;
        }
        String prefix = "Bearer ";
        if (authorizationHeader.length() <= prefix.length()
                || !authorizationHeader.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String token = authorizationHeader.substring(prefix.length()).trim();
        return token.isEmpty() ? null : token;
    }

    public static String claimAsString(Claims claims, String name) {
        Object value = claims.get(name);
        return value == null ? null : String.valueOf(value);
    }

    public static int claimAsInt(Claims claims, String name, int fallback) {
        Object value = claims.get(name);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public static String usernameClaim(Claims claims) {
        return claimAsString(claims, CLAIM_USERNAME);
    }

    public static String roleClaim(Claims claims) {
        return claimAsString(claims, CLAIM_ROLE);
    }

    public static int tokenVersionClaim(Claims claims) {
        return claimAsInt(claims, CLAIM_TOKEN_VERSION, 0);
    }

    public static Long subjectAsUserId(Claims claims) {
        String subject = claims.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("令牌缺少主体标识");
        }
        return Long.valueOf(subject.trim());
    }

    private static String bytesToBase64(byte[] raw) {
        return Base64.getEncoder().encodeToString(raw);
    }

    /** 供工具方法/测试使用：把任意文本视为密钥原文转成合法 Base64。 */
    public static String encodeSecret(String plainSecret) {
        return bytesToBase64(plainSecret.getBytes(StandardCharsets.UTF_8));
    }
}
