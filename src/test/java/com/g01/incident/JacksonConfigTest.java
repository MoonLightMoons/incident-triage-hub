package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g01.incident.config.JacksonConfig;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * 时间字段统一输出带 {@code Z} 的 UTC ISO-8601（评审意见：新增接口的 createdAt 缺少 Z）。
 */
class JacksonConfigTest {

    private ObjectMapper mapper() {
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        Jackson2ObjectMapperBuilderCustomizer customizer = new JacksonConfig().utcLocalDateTimeCustomizer();
        customizer.customize(builder);
        return builder.build();
    }

    @Test
    @DisplayName("LocalDateTime 序列化为 2026-01-01T01:00:00Z")
    void localDateTimeHasZuluSuffix() throws Exception {
        String json = mapper().writeValueAsString(LocalDateTime.of(2026, 1, 1, 1, 0, 0));
        assertEquals("\"2026-01-01T01:00:00Z\"", json);
    }

    @Test
    @DisplayName("毫秒与微秒被截断到秒，保持契约示例格式")
    void fractionIsTruncated() throws Exception {
        String json = mapper().writeValueAsString(LocalDateTime.of(2026, 12, 16, 5, 25, 52, 408346000));
        assertEquals("\"2026-12-16T05:25:52Z\"", json);
    }

    @Test
    @DisplayName("null 仍然序列化为 null")
    void nullIsPreserved() throws Exception {
        assertEquals("null", mapper().writeValueAsString((LocalDateTime) null));
    }
}
