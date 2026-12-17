package com.g01.incident.mapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface StatsMapper {
    record Window(LocalDateTime start, LocalDateTime end) {}
    record Summary(String finalSeverity, String status, long count, BigDecimal avgImpactScore) {}
    record Asset(long assetId, String assetName, long incidentCount, long resolvedSampleCount,
                 BigDecimal avgRecoverySeconds) {}
    record Adoption(long triagedCount, long matchedCount, BigDecimal consistencyRate,
                    long assessmentCount, BigDecimal avgLatencyMs) {}

    List<Summary> summary(Window window);
    List<Asset> assets(Window window);
    Adoption adoption(Window window);
}
