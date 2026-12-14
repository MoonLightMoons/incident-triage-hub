package com.g01.incident.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 防重复上报摘要 {@code dedup_key} 的生成规则（成员 B 主责）。
 *
 * <p>口径（《系统设计方案》§4）：<b>上报人 ID + 资产 ID + 去首尾空白后的标题 + UTC 自然分钟</b>。
 * 同一上报人对同一资产、标题经 {@link String#strip()} 后相同、且落在同一 UTC 自然分钟内的
 * 两次提交必须得到同一个摘要，由数据库唯一索引 {@code uk_biz_incident_dedup} 兜底拦截；
 * 跨自然分钟自然不同，因此不能用“一天内去重”之类的宽口径。
 *
 * <p>为什么是 SHA-256 而不是把原文拼进列里：列宽只有 64 字符，且标题可能含任意字符。
 * 摘要采用定长小写十六进制，恰好 64 位。
 *
 * <p>规范化串使用 {@code \u001F}（单元分隔符）分隔各字段，并对标题做<b>长度前缀</b>，
 * 保证不同字段组合不会因分隔符出现在标题里而拼出同一个字符串。
 */
public final class DedupKeyFactory {

    private static final char FIELD_SEP = '\u001F';

    private DedupKeyFactory() {
    }

    /** 取当前 UTC 自然分钟的起点（秒）。 */
    public static Instant minuteStart(Instant now) {
        return now.truncatedTo(ChronoUnit.MINUTES);
    }

    /**
     * 生成 {@code dedup_key}。
     *
     * @param reporterId 上报人 ID
     * @param assetId    资产 ID
     * @param title      工单标题（内部会 strip）
     * @param now        服务端当前时间（必须来自注入的 UTC {@code Clock}）
     */
    public static String of(long reporterId, long assetId, String title, Instant now) {
        return sha256Hex(canonicalize(reporterId, assetId, title, minuteStart(now)));
    }

    /** 规范化串（可见于日志排查，但不含用户正文以外的敏感信息）。 */
    static String canonicalize(long reporterId, long assetId, String title, Instant minuteStart) {
        String normalized = normalizeTitle(title);
        return reporterId + String.valueOf(FIELD_SEP)
                + assetId + FIELD_SEP
                + minuteStart.getEpochSecond() + FIELD_SEP
                + normalized.length() + FIELD_SEP
                + normalized;
    }

    /** 标题规范化：只去首尾空白，不做大小写折叠（需求未要求忽略大小写）。 */
    public static String normalizeTitle(String title) {
        return title == null ? "" : title.strip();
    }

    private static String sha256Hex(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", ex);
        }
    }
}
