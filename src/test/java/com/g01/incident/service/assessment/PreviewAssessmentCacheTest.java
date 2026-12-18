package com.g01.incident.service.assessment;

import static org.junit.jupiter.api.Assertions.*;

import com.g01.incident.service.port.AssessmentPort.AssessmentOutcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PreviewAssessmentCacheTest {

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant start) {
            this.instant = start;
        }

        void advance(Duration delta) {
            this.instant = this.instant.plus(delta);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static AssessmentOutcome sample(int score, String severity) {
        return new AssessmentOutcome(
                "LLM_API", "test-model", severity, score, "影响范围", "根因推测", "1. 处置步骤", 120);
    }

    @Test
    void reusesExactMatchOnceAndConsumesIt() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00Z"));
        PreviewAssessmentCache cache = new PreviewAssessmentCache(clock, Duration.ofMinutes(10), 100);

        AssessmentOutcome expected = sample(68, "P1");
        cache.put(7L, 12L, " 教务系统异常 ", " 成绩无法查询 ", expected);

        Optional<AssessmentOutcome> hit = cache.consume(7L, 12L, "教务系统异常", "成绩无法查询");
        assertTrue(hit.isPresent());
        assertEquals(expected, hit.get());

        // 单次消费后再次提交必须重新评估
        assertTrue(cache.consume(7L, 12L, "教务系统异常", "成绩无法查询").isEmpty());
    }

    @Test
    void isolatesByUserAssetTitleAndDescription() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00Z"));
        PreviewAssessmentCache cache = new PreviewAssessmentCache(clock, Duration.ofMinutes(10), 100);

        AssessmentOutcome expected = sample(44, "P2");
        cache.put(1L, 10L, "标题A", "描述A", expected);

        assertTrue(cache.consume(2L, 10L, "标题A", "描述A").isEmpty());
        assertTrue(cache.consume(1L, 11L, "标题A", "描述A").isEmpty());
        assertTrue(cache.consume(1L, 10L, "标题B", "描述A").isEmpty());
        assertTrue(cache.consume(1L, 10L, "标题A", "描述B").isEmpty());
        assertEquals(Optional.of(expected), cache.consume(1L, 10L, "标题A", "描述A"));
    }

    @Test
    void expiresAfterTtl() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00Z"));
        PreviewAssessmentCache cache = new PreviewAssessmentCache(clock, Duration.ofMinutes(10), 100);

        cache.put(1L, 10L, "标题", "描述", sample(55, "P2"));
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));

        assertTrue(cache.consume(1L, 10L, "标题", "描述").isEmpty());
    }

    @Test
    void overwritesOnRepeatedPreviewAndRespectsMaxCapacity() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00Z"));
        PreviewAssessmentCache cache = new PreviewAssessmentCache(clock, Duration.ofMinutes(10), 2);

        cache.put(1L, 10L, "T1", "D1", sample(30, "P3"));
        cache.put(1L, 10L, "T1", "D1", sample(72, "P1"));
        cache.put(1L, 10L, "T2", "D2", sample(40, "P2"));
        // 达到上限 2 后再写入 T3，应淘汰最早写入的 T1
        cache.put(1L, 10L, "T3", "D3", sample(88, "P0"));

        assertTrue(cache.consume(1L, 10L, "T1", "D1").isEmpty());
        assertEquals(40, cache.consume(1L, 10L, "T2", "D2").orElseThrow().impactScore());
        assertEquals(88, cache.consume(1L, 10L, "T3", "D3").orElseThrow().impactScore());
    }
}
