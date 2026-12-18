package com.g01.incident;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 校验 sql/seed.sql 中的 BCrypt 摘要可被 Spring 的 BCryptPasswordEncoder 接受。
 *
 * <p>这是阶段一唯一不依赖数据库的自动化验证：若 Python 生成的 $2b$ 摘要与 Spring 不兼容，
 * 阶段二登录会直接失败，故在构建阶段提前暴露（QA-02 / QA-03 的准入前提）。
 */
class SeedCredentialTest {

    private static final String DEMO_PASSWORD = "Passw0rd!2026";
    private static final int EXPECTED_USER_COUNT = 10;
    private static final Pattern BCRYPT_HASH = Pattern.compile("'\\$(2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53})'");

    @Test
    @DisplayName("seed.sql 中全部账号的密码摘要均可通过 BCrypt 校验")
    void seedHashesAreVerifiable() throws IOException {
        Path seedFile = Path.of("sql", "seed.sql");
        assertThat(seedFile)
                .as("seed.sql 应位于项目根目录的 sql/ 下")
                .exists();

        String content = Files.readString(seedFile, StandardCharsets.UTF_8);
        Matcher matcher = BCRYPT_HASH.matcher(content);
        List<String> hashes = matcher.results()
                .map(result -> "$" + result.group(1))
                .toList();

        assertThat(hashes)
                .as("种子脚本中的账号数量应满足主表 ≥10 条要求（R1–R4 / A1–A4 / M1–M2）")
                .hasSize(EXPECTED_USER_COUNT);

        PasswordEncoder encoder = new BCryptPasswordEncoder();
        for (String hash : hashes) {
            assertThat(encoder.matches(DEMO_PASSWORD, hash))
                    .as("摘要 %s 应能校验演示口令", hash)
                    .isTrue();
        }
    }
}
