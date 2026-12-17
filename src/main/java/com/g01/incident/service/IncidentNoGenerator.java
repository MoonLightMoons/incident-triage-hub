package com.g01.incident.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;

/**
 * 对人可读工单号生成器（成员 B 主责）。
 *
 * <p>格式：{@code INC + yyyyMMdd(UTC) + '-' + 5 位大写字母数字}，例如 {@code INC20261120-8K4NR}。
 * 与自增主键解耦，仅用于展示与检索（{@code incident_no} 上仍有唯一索引）。
 *
 * <p>字符表剔除了易混淆的 {@code I/L/O/U}，降低电话或当面口述时的录入错误。
 * 5 位共 32^5 ≈ 3355 万种组合，同一天内的碰撞概率极低；若仍发生唯一键冲突，
 * 由调用方在有限次数内重新生成——<b>绝不能</b>把工单号碰撞误判为用户重复上报。
 */
@Component
public class IncidentNoGenerator {

    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int RANDOM_LENGTH = 5;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public IncidentNoGenerator(Clock clock) {
        this.clock = clock;
    }

    public String next() {
        StringBuilder builder = new StringBuilder("INC")
                .append(DATE_FORMAT.format(LocalDate.now(clock)))
                .append('-');
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            builder.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }
}
