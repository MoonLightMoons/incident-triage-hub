package com.g01.incident.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 时间字段序列化统一为 UTC ISO-8601（成员 B 维护）。
 *
 * <p>背景：库内时间列统一按 UTC 存储（{@code DATETIME(6)}），Java 侧用 {@link LocalDateTime}
 * 承载"本就没有时区"的 UTC 值。Jackson 默认会把 {@code LocalDateTime} 写成
 * {@code 2026-01-01T01:00:00}，缺少契约要求的 {@code Z} 后缀，前端会按本机时区二次换算。
 *
 * <p>因此这里统一注册序列化器，输出形如 {@code 2026-01-01T01:00:00Z}。反序列化不受影响：
 * 入参时间字段使用 {@code OffsetDateTime}，由业务层显式换算。
 */
@Configuration
public class JacksonConfig {

    private static final DateTimeFormatter UTC_SECONDS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer utcLocalDateTimeCustomizer() {
        return builder -> builder.serializerByType(LocalDateTime.class, new UtcLocalDateTimeSerializer());
    }

    /** 把 UTC 的 {@code LocalDateTime} 输出为带 Z 的 ISO-8601 字符串。 */
    static class UtcLocalDateTimeSerializer extends JsonSerializer<LocalDateTime> {
        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializerProvider serializers)
                throws IOException {
            if (value == null) {
                gen.writeNull();
            } else {
                gen.writeString(UTC_SECONDS.format(value));
            }
        }
    }
}
