package com.g01.incident.vo;

public record LlmConfigView(boolean enabled,
                            String baseUrl,
                            boolean apiKeyConfigured,
                            String apiKeyMasked,
                            String modelName,
                            double temperature,
                            Integer maxTokens,
                            int connectTimeoutMs,
                            int readTimeoutMs,
                            String systemPrompt,
                            String source) {}
