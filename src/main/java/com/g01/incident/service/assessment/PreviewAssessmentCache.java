package com.g01.incident.service.assessment;

import com.g01.incident.service.port.AssessmentPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 预评估短期服务端缓存：同一上报人针对相同资产、标题与描述完成预评估后，
 * 在有效期内直接提交工单时复用服务端已计算的结果，保证分数与建议一致且避免重复调用大模型。
 */
@Component
public class PreviewAssessmentCache {

    static final Duration DEFAULT_TTL = Duration.ofMinutes(10);
    static final int DEFAULT_MAX_ENTRIES = 1000;

    private record CacheKey(long userId, long assetId, String contentHash) {
    }

    private record Entry(AssessmentPort.AssessmentOutcome outcome, Instant expiresAt) {
    }

    private final Clock clock;
    private final Duration ttl;
    private final int maxEntries;
    private final Map<CacheKey, Entry> store;

    @Autowired
    public PreviewAssessmentCache(Clock clock) {
        this(clock, DEFAULT_TTL, DEFAULT_MAX_ENTRIES);
    }

    PreviewAssessmentCache(Clock clock, Duration ttl, int maxEntries) {
        this.clock = clock;
        this.ttl = ttl;
        this.maxEntries = Math.max(1, maxEntries);
        this.store = new LinkedHashMap<>(64, 0.75f, false);
    }

    public synchronized void put(long userId, long assetId, String title, String description,
                                 AssessmentPort.AssessmentOutcome outcome) {
        if (outcome == null) {
            return;
        }
        Instant now = clock.instant();
        purgeExpired(now);
        CacheKey key = keyOf(userId, assetId, title, description);
        // 先删再插，保证覆盖刷新时移动到队尾（最新）
        store.remove(key);
        while (store.size() >= maxEntries) {
            Iterator<CacheKey> it = store.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
        store.put(key, new Entry(outcome, now.plus(ttl)));
    }

    /** 命中且未过期则取出并消费（单次有效）；否则返回空。 */
    public synchronized Optional<AssessmentPort.AssessmentOutcome> consume(
            long userId, long assetId, String title, String description) {
        CacheKey key = keyOf(userId, assetId, title, description);
        Entry entry = store.remove(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (clock.instant().isAfter(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.outcome());
    }

    public synchronized void clear() {
        store.clear();
    }

    private void purgeExpired(Instant now) {
        store.entrySet().removeIf(e -> now.isAfter(e.getValue().expiresAt()));
    }

    private static CacheKey keyOf(long userId, long assetId, String title, String description) {
        String normalizedTitle = title == null ? "" : title.strip();
        String normalizedDesc = description == null ? "" : description.strip();
        String payload = normalizedTitle + "\u0000" + normalizedDesc;
        return new CacheKey(userId, assetId, sha256Hex(payload));
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
