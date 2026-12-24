package com.g01.incident.dto;

import jakarta.validation.constraints.*;

import static com.g01.incident.common.util.Texts.trim;

public record LlmConfigChange(@NotNull Boolean enabled,
                              @Size(max=255) String baseUrl,
                              @Size(max=255) String apiKey,
                              Boolean clearApiKey,
                              @Size(max=128) String modelName,
                              @NotNull @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
                              @Positive Integer maxTokens,
                              @NotNull @Min(500) @Max(60000) Integer connectTimeoutMs,
                              @NotNull @Min(1000) @Max(120000) Integer readTimeoutMs,
                              @Size(max=4000) String systemPrompt) {
    public LlmConfigChange {
        baseUrl = baseUrl == null ? "" : trim(baseUrl);
        apiKey = apiKey == null ? null : apiKey.strip();
        modelName = modelName == null ? "" : trim(modelName);
        systemPrompt = systemPrompt == null ? "" : trim(systemPrompt);
    }
}
