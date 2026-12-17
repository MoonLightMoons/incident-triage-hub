package com.g01.incident.foundation;

import com.g01.incident.common.enums.SeverityCode;
import com.g01.incident.common.enums.UserRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

public final class Models {
    private Models() {}

    static String trim(String s) {
        return s == null ? null : s.strip();
    }

    static String normalize(String s) {
        return s == null ? null : trim(s).toLowerCase(Locale.ROOT);
    }

    static boolean validPassword(String s) {
        return s != null && s.codePointCount(0, s.length()) >= 8 && s.codePointCount(0, s.length()) <= 64
                && s.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public record Register(@NotNull @Pattern(regexp="[a-z0-9_]{3,32}") String username,
                           String password, @NotBlank @Size(max=64) String realName,
                           @Size(max=100) String department, @Size(max=32) String phone) {
        public Register {
            username = normalize(username);
            realName = trim(realName);
            department = trim(department);
            phone = trim(phone);
        }
    }

    public record Login(@NotBlank @Size(max=32) String username, String password) {
        public Login { username = normalize(username); }
    }
    public record PasswordChange(String oldPassword, String newPassword) {}
    public record Token(String accessToken, String tokenType, long expiresInSeconds) {}
    public record User(long id, String username, String realName, UserRole role,
                       String department, String phone, int status) {}
    public record RoleChange(@NotNull UserRole role) {}
    public record StatusChange(@NotNull @Min(0) @Max(1) Integer status) {}

    public record Asset(long id, String assetCode, String assetName, String category, int criticality,
                        String ownerName, int slaResponseMin, int status) {}
    public record NewAsset(@NotBlank @Size(max=32) String assetCode,
                           @NotBlank @Size(max=100) String assetName, @NotBlank @Size(max=64) String category,
                           @NotNull @Min(1) @Max(5) Integer criticality, @Size(max=64) String ownerName,
                           @NotNull @Positive Integer slaResponseMin, @Min(0) @Max(1) Integer status) {
        public NewAsset {
            assetCode = trim(assetCode);
            assetName = trim(assetName);
            category = trim(category);
            ownerName = trim(ownerName);
            if (status == null) status = 1;
        }
    }
    public record AssetChange(@Size(min=1,max=100) String assetName, @Size(min=1,max=64) String category,
                              @Min(1) @Max(5) Integer criticality, @Size(max=64) String ownerName,
                              @Positive Integer slaResponseMin, @Min(0) @Max(1) Integer status) {
        public AssetChange {
            assetName = trim(assetName);
            category = trim(category);
            ownerName = trim(ownerName);
        }
    }

    public record Rule(long id, SeverityCode severityCode, String severityName, int scoreMin,
                       int scoreMax, int slaResolveHours, String aiPromptHint) {}
    public record Band(@NotNull SeverityCode severityCode, @NotNull @Min(0) @Max(100) Integer scoreMin,
                       @NotNull @Min(0) @Max(100) Integer scoreMax) {}
    public record RuleChange(@Size(min=1,max=32) String severityName, @Positive Integer slaResolveHours,
                             @Size(max=500) String aiPromptHint, @Size(min=4,max=4) List<@NotNull @Valid Band> scoreBands) {
        public RuleChange {
            severityName = trim(severityName);
            aiPromptHint = trim(aiPromptHint);
        }
    }

    public record LocalAssetScore(@NotNull @Min(1) @Max(5) Integer criticality,
                                  @NotNull @Min(0) @Max(100) Integer score) {}

    public record LocalSignalTier(@NotNull @Min(1) @Max(100) Integer bonus,
                                  @NotEmpty @Size(max=50) List<@NotBlank @Size(max=64) String> keywords,
                                  @NotBlank @Size(max=1000) String affectedScope,
                                  @NotBlank @Size(max=1000) String rootCauseGuess,
                                  @NotBlank @Size(max=2000) String mitigationSteps) {
        public LocalSignalTier {
            keywords = keywords == null ? null : keywords.stream().map(Models::trim).toList();
            affectedScope = trim(affectedScope);
            rootCauseGuess = trim(rootCauseGuess);
            mitigationSteps = trim(mitigationSteps);
        }
    }

    public record LocalRuleChange(@NotNull @Size(min=5,max=5) List<@NotNull @Valid LocalAssetScore> assetScores,
                                  @NotNull @Size(max=20) List<@NotNull @Valid LocalSignalTier> signalTiers) {}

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

    public record LlmConfigChange(@NotNull Boolean enabled,
                                  @Size(max=255) String baseUrl,
                                  @Size(max=255) String apiKey,
                                  Boolean clearApiKey,
                                  @Size(max=128) String modelName,
                                  @NotNull @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
                                  @Min(64) @Max(32768) Integer maxTokens,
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
}
