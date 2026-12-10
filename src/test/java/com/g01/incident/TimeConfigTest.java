package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.config.TimeConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 时间基准一致性校验。
 *
 * <p>用于证明：通过注入的 Clock 取得的 {@code LocalDateTime} 与 UTC 瞬时一致，
 * 不会因开发机处于 GMT+8 而偏移 8 小时（这会让 SLA 判定与统计报表复算失准）。
 */
class TimeConfigTest {

    @Test
    @DisplayName("默认 Clock 为 UTC 时区")
    void clockIsUtc() {
        Clock clock = new TimeConfig().utcClock();
        assertEquals(ZoneOffset.UTC, clock.getZone(), "全局时钟必须是 UTC");
    }

    @Test
    @DisplayName("LocalDateTime.now(clock) 与 UTC 瞬时一致（偏差 < 1 秒）")
    void localDateTimeFromClockMatchesUtcInstant() {
        Clock clock = new TimeConfig().utcClock();
        LocalDateTime fromClock = LocalDateTime.now(clock);
        Instant utcNow = Instant.now();
        long driftMillis = Math.abs(
                Duration.between(utcNow, fromClock.toInstant(ZoneOffset.UTC)).toMillis());
        assertTrue(driftMillis < 1000, "与 UTC 瞬时偏差应小于 1 秒，实际 " + driftMillis + " ms");
    }
}
