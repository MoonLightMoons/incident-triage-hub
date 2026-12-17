package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.service.DedupKeyFactory;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 防重摘要口径校验（成员 B，对应验收 QA-16）。
 *
 * <p>必须成立的等价关系：同一上报人 + 同一资产 + 去首尾空白后相同的标题 + 同一 UTC 自然分钟
 * → 同一个 {@code dedup_key}；四项任一不同（尤其是跨自然分钟）→ 必须不同。
 */
class DedupKeyFactoryTest {

    private static final long REPORTER = 3L;
    private static final long ASSET = 1L;
    private static final Instant NOW = Instant.parse("2026-11-20T01:35:42.123456Z");

    @Test
    @DisplayName("同一自然分钟内的相同输入得到相同摘要")
    void sameMinuteSameInputIsStable() {
        String first = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", NOW);
        String second = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录",
                NOW.plusSeconds(10));
        assertEquals(first, second);
    }

    @Test
    @DisplayName("标题首尾空白不影响摘要")
    void titleIsStripped() {
        String plain = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", NOW);
        String padded = DedupKeyFactory.of(REPORTER, ASSET, "   统一认证无法登录\t\n", NOW);
        assertEquals(plain, padded);
    }

    @Test
    @DisplayName("跨 UTC 自然分钟视为不同提交")
    void differentMinuteProducesDifferentKey() {
        String currentMinute = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", NOW);
        Instant nextMinute = NOW.truncatedTo(ChronoUnit.MINUTES).plusSeconds(60);
        assertNotEquals(currentMinute, DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", nextMinute));
    }

    @Test
    @DisplayName("上报人 / 资产 / 标题任一不同即不同摘要")
    void anyFieldDifferenceProducesDifferentKey() {
        String base = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", NOW);
        assertNotEquals(base, DedupKeyFactory.of(REPORTER + 1, ASSET, "统一认证无法登录", NOW));
        assertNotEquals(base, DedupKeyFactory.of(REPORTER, ASSET + 1, "统一认证无法登录", NOW));
        assertNotEquals(base, DedupKeyFactory.of(REPORTER, ASSET, "教务系统无法登录", NOW));
    }

    @Test
    @DisplayName("摘要恰为 64 位小写十六进制，可放进 VARCHAR(64) 唯一索引")
    void keyIsSha256Hex() {
        String key = DedupKeyFactory.of(REPORTER, ASSET, "统一认证无法登录", NOW);
        assertEquals(64, key.length());
        assertTrue(key.matches("[0-9a-f]{64}"), "实际值：" + key);
    }

    @Test
    @DisplayName("minuteStart 截断到分钟且不改变瞬时顺序")
    void minuteStartTruncates() {
        Instant start = DedupKeyFactory.minuteStart(NOW);
        assertEquals(Instant.parse("2026-11-20T01:35:00Z"), start);
        assertEquals(start, DedupKeyFactory.minuteStart(NOW.plusSeconds(10)));
        assertEquals(start.plusSeconds(60), DedupKeyFactory.minuteStart(NOW.plusSeconds(60)));
    }

    @Test
    @DisplayName("分隔符出现在标题中也不会与字段边界混淆")
    void delimiterInsideTitleDoesNotCollide() {
        // 若直接把字段拼接，下列两组的原始字符串会撞在一起
        String a = DedupKeyFactory.of(1L, 2L, "x\u001F3", NOW);
        String b = DedupKeyFactory.of(1L, 2L, "x", NOW);
        assertNotEquals(a, b);
    }
}
