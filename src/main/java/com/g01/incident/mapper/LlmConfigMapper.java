package com.g01.incident.mapper;

import java.math.BigDecimal;
import org.apache.ibatis.annotations.Param;

public interface LlmConfigMapper {
    record StoredConfig(int enabled, String baseUrl, String encryptedKey, String modelName,
                        BigDecimal temperature, Integer maxTokens, int connectTimeoutMs,
                        int readTimeoutMs, String systemPrompt) {}

    StoredConfig load(@Param("id") long id, @Param("lock") boolean lock);
    void upsert(@Param("id") long id, @Param("row") StoredConfig row);
}
