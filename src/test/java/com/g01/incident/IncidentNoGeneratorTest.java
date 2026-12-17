package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.service.IncidentNoGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 工单号格式与唯一性校验（成员 B）。
 *
 * <p>格式固定为 {@code INC + UTC 日期 + '-' + 5 位大写字母数字}，
 * 长度 17，可安全放进 {@code VARCHAR(32)}；随机段剔除易混淆字符。
 */
class IncidentNoGeneratorTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-11-20T01:02:03Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("格式为 INC + yyyyMMdd(UTC) + '-' + 5 位随机段")
    void formatMatchesContract() {
        IncidentNoGenerator generator = new IncidentNoGenerator(FIXED_CLOCK);
        String no = generator.next();
        assertTrue(no.matches("INC20261120-[0-9A-HJKMNP-TV-Z]{5}"), "实际值：" + no);
        assertEquals(17, no.length());
    }

    @Test
    @DisplayName("随机段不含易混淆的 I / L / O / U")
    void alphabetExcludesAmbiguousCharacters() {
        IncidentNoGenerator generator = new IncidentNoGenerator(FIXED_CLOCK);
        for (int i = 0; i < 200; i++) {
            String randomPart = generator.next().substring(12);
            assertTrue(randomPart.matches("[0-9A-HJKMNP-TV-Z]{5}"), "实际值：" + randomPart);
        }
    }

    @Test
    @DisplayName("日期段来自注入的 UTC 时钟，不受本机时区影响")
    void dateComesFromInjectedClock() {
        // UTC 2026-11-20T23:30 → 本机（GMT+8）已是 21 日，但工单号必须仍是 20261120
        Clock lateNight = Clock.fixed(Instant.parse("2026-11-20T23:30:00Z"), ZoneOffset.UTC);
        assertTrue(new IncidentNoGenerator(lateNight).next().startsWith("INC20261120-"));
    }

    @Test
    @DisplayName("连续生成 1000 个工单号无重复")
    void generatesDistinctNumbers() {
        IncidentNoGenerator generator = new IncidentNoGenerator(FIXED_CLOCK);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            assertTrue(seen.add(generator.next()), "出现重复工单号");
        }
        assertEquals(1000, seen.size());
    }
}
