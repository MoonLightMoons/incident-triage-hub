package com.g01.incident.foundation;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.foundation.Models.LlmConfigChange;
import com.g01.incident.foundation.Models.LlmConfigView;
import com.g01.incident.mapper.LlmConfigMapper;
import com.g01.incident.security.SecretCipher;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 外部 LLM 动态配置服务：支持管理员在页面实时调整接口地址、模型、采样温度、超时及自定义系统提示词。
 *
 * <p>数据库未配置时自动继承环境变量基线；对外视图与审计日志均严格脱敏，绝不暴露明文 API Key。
 */
@Service
public class LlmConfigService {

    private static final Logger log = LoggerFactory.getLogger(LlmConfigService.class);
    private static final long SINGLETON_ID = 1L;

    public static final String DEFAULT_SYSTEM_PROMPT = """
            你是高校信息中心与企业 IT 运维事件分诊专家，擅长结合资产重要度、分级规则与现场排查线索客观评估故障影响并给出可落地处置建议。""";

    public record RuntimeConfig(boolean enabled,
                                String baseUrl,
                                String apiKey,
                                String modelName,
                                double temperature,
                                Integer maxTokens,
                                int connectTimeoutMs,
                                int readTimeoutMs,
                                String systemPrompt,
                                String source) {
        public LlmConfigView toView() {
            boolean hasKey = apiKey != null && !apiKey.isBlank();
            return new LlmConfigView(
                    enabled,
                    baseUrl == null ? "" : baseUrl,
                    hasKey,
                    maskKey(apiKey),
                    modelName == null ? "" : modelName,
                    temperature,
                    maxTokens,
                    connectTimeoutMs,
                    readTimeoutMs,
                    systemPrompt == null ? "" : systemPrompt,
                    source
            );
        }
    }

    private final LlmConfigMapper llmConfig;
    private final AdminAudit audit;
    private final SecretCipher cipher;
    private final PreviewAssessmentCache previewCache;
    private final RuntimeConfig envFallback;
    private volatile RuntimeConfig cached;

    public LlmConfigService(LlmConfigMapper llmConfig,
                            AdminAudit audit,
                            SecretCipher cipher,
                            PreviewAssessmentCache previewCache,
                            @Value("${AI_BASE_URL:}") String envBase,
                            @Value("${AI_API_KEY:}") String envKey,
                            @Value("${AI_MODEL:}") String envModel,
                            @Value("${AI_CONNECT_TIMEOUT_MS:3000}") int envConnect,
                            @Value("${AI_READ_TIMEOUT_MS:15000}") int envRead) {
        this.llmConfig = llmConfig;
        this.audit = audit;
        this.cipher = cipher;
        this.previewCache = previewCache;
        String base = envBase == null ? "" : envBase.strip();
        String key = envKey == null ? "" : envKey.strip();
        String model = envModel == null ? "" : envModel.strip();
        boolean envReady = !base.isBlank() && !key.isBlank() && !model.isBlank();
        this.envFallback = new RuntimeConfig(
                envReady,
                base,
                key,
                model,
                0.3,
                null,
                envConnect > 0 ? envConnect : 3000,
                envRead > 0 ? envRead : 15000,
                "",
                "ENV"
        );
    }

    @Transactional(readOnly = true)
    public LlmConfigView getView() {
        return load(false).toView();
    }

    /** 供外部模型客户端实时读取；旧库未初始化表或异常时回退环境变量基线，不阻断业务。 */
    public RuntimeConfig getForRuntime() {
        RuntimeConfig snapshot = cached;
        if (snapshot != null) {
            return snapshot;
        }
        try {
            RuntimeConfig loaded = load(false);
            cached = loaded;
            return loaded;
        } catch (DataAccessException ex) {
            log.warn("读取 LLM 动态配置表失败，回退环境变量配置: {}", ex.getMessage());
            return envFallback;
        }
    }

    @Transactional
    public LlmConfigView update(LlmConfigChange input) {
        RuntimeConfig before = load(true);
        String nextKey;
        if (Boolean.TRUE.equals(input.clearApiKey())) {
            nextKey = "";
        } else if (input.apiKey() != null && !input.apiKey().isBlank()) {
            nextKey = input.apiKey();
        } else {
            nextKey = before.apiKey() == null ? "" : before.apiKey();
        }

        String baseUrl = input.baseUrl() == null ? "" : input.baseUrl();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String modelName = input.modelName() == null ? "" : input.modelName();
        boolean enabled = Boolean.TRUE.equals(input.enabled());

        if (!baseUrl.isBlank()) {
            validateUrl(baseUrl);
        }
        if (enabled) {
            if (baseUrl.isBlank()) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "启用外部模型时必须填写服务地址（baseUrl）");
            }
            if (modelName.isBlank()) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "启用外部模型时必须填写模型名称");
            }
            if (nextKey.isBlank()) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "启用外部模型时必须配置 API Key");
            }
        }

        double temp = BigDecimal.valueOf(input.temperature()).setScale(2, RoundingMode.HALF_UP).doubleValue();
        RuntimeConfig next = new RuntimeConfig(
                enabled,
                baseUrl,
                nextKey,
                modelName,
                temp,
                input.maxTokens(),
                input.connectTimeoutMs(),
                input.readTimeoutMs(),
                input.systemPrompt() == null ? "" : input.systemPrompt(),
                "DATABASE"
        );

        boolean keyChanged = !nextKey.equals(before.apiKey());
        LlmConfigView beforeView = before.toView();
        LlmConfigView nextView = next.toView();
        String encryptedKey = cipher.encrypt(next.apiKey());
        if (!"DATABASE".equals(before.source()) || keyChanged || !beforeView.equals(nextView)) {
            llmConfig.upsert(SINGLETON_ID, new LlmConfigMapper.StoredConfig(
                    next.enabled() ? 1 : 0,
                    next.baseUrl(),
                    encryptedKey,
                    next.modelName(),
                    BigDecimal.valueOf(next.temperature()).setScale(2, RoundingMode.HALF_UP),
                    next.maxTokens(),
                    next.connectTimeoutMs(),
                    next.readTimeoutMs(),
                    next.systemPrompt()
            ));
            audit.llmConfig(beforeView, nextView);
        }
        Runnable applyAfterCommit = () -> {
            cached = next;
            previewCache.clear();
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    applyAfterCommit.run();
                }
            });
        } else {
            applyAfterCommit.run();
        }
        return nextView;
    }

    /** 解析待测试的模型配置（支持直接使用表单中尚未保存的参数；留空 API Key 时复用已存密钥，不落库）。 */
    @Transactional(readOnly = true)
    public RuntimeConfig resolveForTest(LlmConfigChange input) {
        RuntimeConfig current = load(false);
        if (input == null) {
            return current;
        }
        String nextKey;
        if (Boolean.TRUE.equals(input.clearApiKey())) {
            nextKey = "";
        } else if (input.apiKey() != null && !input.apiKey().isBlank()) {
            nextKey = input.apiKey();
        } else {
            nextKey = current.apiKey() == null ? "" : current.apiKey();
        }
        String baseUrl = input.baseUrl() == null ? "" : input.baseUrl();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String modelName = input.modelName() == null ? "" : input.modelName();
        if (baseUrl.isBlank()) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "测试连接前请填写服务地址（baseUrl）");
        }
        validateUrl(baseUrl);
        if (modelName.isBlank()) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "测试连接前请填写模型名称");
        }
        if (nextKey.isBlank()) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "测试连接前请配置 API Key");
        }
        return new RuntimeConfig(
                true,
                baseUrl,
                nextKey,
                modelName,
                input.temperature(),
                input.maxTokens(),
                input.connectTimeoutMs(),
                input.readTimeoutMs(),
                input.systemPrompt() == null ? "" : input.systemPrompt(),
                "TEST"
        );
    }

    private RuntimeConfig load(boolean lock) {
        var row = llmConfig.load(SINGLETON_ID, lock);
        if (row == null) return envFallback;
        return new RuntimeConfig(row.enabled() == 1, row.baseUrl(), cipher.decrypt(row.encryptedKey()),
                row.modelName(), row.temperature() == null ? 0.3 : row.temperature().doubleValue(),
                row.maxTokens(), row.connectTimeoutMs(), row.readTimeoutMs(), row.systemPrompt(), "DATABASE");
    }

    static void validateUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (uri.getHost() == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw BusinessException.of(ErrorCode.PARAM_INVALID, "服务地址必须为合法的 http:// 或 https:// 地址");
            }
        } catch (IllegalArgumentException ex) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "服务地址格式不合法");
        }
    }

    static String maskKey(String key) {
        if (key == null || key.isBlank()) return "";
        String trimmed = key.strip();
        if (trimmed.length() <= 8) return "****";
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }
}
