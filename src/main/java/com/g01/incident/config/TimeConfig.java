package com.g01.incident.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 全局时间基准。
 *
 * <p>系统约定：所有时间列以 UTC 语义写入 {@code DATETIME(6)}，对外序列化为 ISO-8601（UTC）。
 * 为保证口径一致，服务层<b>必须</b>注入本 {@link Clock} 取当前时间，禁止直接调用
 * {@code LocalDateTime.now()} / {@code Instant.now()}——后者会带上 JVM 默认时区偏移，
 * 导致 SLA 计算与统计报表（成员 C 负责）出现不可复现的偏差。
 *
 * <pre>
 * // 正确
 * LocalDateTime now = LocalDateTime.now(clock);
 * // 错误（本机为 GMT+8 时写入，会比 UTC 快 8 小时）
 * LocalDateTime now = LocalDateTime.now();
 * </pre>
 *
 * <p>单元测试可用 {@code Clock.fixed(...)} 直接替换，无需改动业务代码。
 */
@Configuration
public class TimeConfig {

    /** UTC 时钟。注入点：{@code private final Clock clock;} */
    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}
