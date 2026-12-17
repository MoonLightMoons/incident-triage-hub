package com.g01.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.g01.incident.common.enums.UserRole;
import com.g01.incident.config.JwtProperties;
import com.g01.incident.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * JWT 签发/校验闭环自测（不依赖数据库与 Spring 上下文）。
 *
 * <p>覆盖阶段一最容易踩坑的两点：jjwt 0.12.x 的新 API 是否用对、密钥长度校验是否真的拦住弱密钥。
 */
class JwtTokenProviderTest {

    private static final String DEV_SECRET =
            "ZGV2LW9ubHktc2VjcmV0LWtleS1tdXN0LWJlLWF0LWxlYXN0LTMyLWJ5dGVzIQ==";

    private JwtTokenProvider newProvider(String secret, long expireHours) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setExpireHours(expireHours);
        return new JwtTokenProvider(properties);
    }

    @Test
    @DisplayName("签发的令牌可解析，且载荷字段完整")
    void roundTripCarriesAllClaims() {
        JwtTokenProvider provider = newProvider(DEV_SECRET, 8);

        String token = provider.createToken(42L, "r1", UserRole.REPORTER, 3);
        Claims claims = provider.parse(token).getPayload();

        assertThat(JwtTokenProvider.subjectAsUserId(claims)).isEqualTo(42L);
        assertThat(JwtTokenProvider.usernameClaim(claims)).isEqualTo("r1");
        assertThat(JwtTokenProvider.roleClaim(claims)).isEqualTo("REPORTER");
        assertThat(JwtTokenProvider.tokenVersionClaim(claims)).isEqualTo(3);
        assertThat(provider.expireSeconds()).isEqualTo(8 * 3600L);
    }

    @Test
    @DisplayName("签名被篡改的令牌必须被拒绝")
    void rejectsTamperedSignature() {
        JwtTokenProvider provider = newProvider(DEV_SECRET, 8);
        String token = provider.createToken(1L, "m1", UserRole.ADMIN, 0);

        // Base64URL 末字符可能包含填充位，直接改变测试签名字节以保证样本不同。
        int start = token.lastIndexOf('.') + 1;
        byte[] signature = Base64.getUrlDecoder().decode(token.substring(start));
        signature[0] ^= 1;
        String tampered = token.substring(0, start) + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);

        assertThatThrownBy(() -> provider.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("用另一把密钥签发的令牌必须被拒绝")
    void rejectsForeignKey() {
        String otherSecret = Base64.getEncoder().encodeToString("another-secret-key-with-32-bytes!!".getBytes());
        String foreignToken = newProvider(otherSecret, 8).createToken(1L, "r1", UserRole.REPORTER, 0);

        JwtTokenProvider provider = newProvider(DEV_SECRET, 8);
        assertThatThrownBy(() -> provider.parse(foreignToken)).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("密钥不足 32 字节时必须启动即失败")
    void rejectsWeakSecret() {
        String weak = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> newProvider(weak, 8))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }

    @Test
    @DisplayName("Authorization 头解析：非法前缀与空令牌均返回 null")
    void parsesBearerHeader() {
        JwtTokenProvider provider = newProvider(DEV_SECRET, 8);

        assertThat(provider.extractBearer("Bearer abc.def.ghi")).isEqualTo("abc.def.ghi");
        assertThat(provider.extractBearer("bearer abc.def.ghi")).isEqualTo("abc.def.ghi");
        assertThat(provider.extractBearer("Basic abc")).isNull();
        assertThat(provider.extractBearer("Bearer ")).isNull();
        assertThat(provider.extractBearer(null)).isNull();
    }

    @Test
    void rejectsExpiredToken() {
        var key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(Base64.getDecoder().decode(DEV_SECRET));
        String expired = io.jsonwebtoken.Jwts.builder().subject("1")
                .expiration(new java.util.Date(1000)).signWith(key).compact();
        assertThatThrownBy(() -> newProvider(DEV_SECRET, 8).parse(expired))
                .isInstanceOf(io.jsonwebtoken.ExpiredJwtException.class);
    }
}
