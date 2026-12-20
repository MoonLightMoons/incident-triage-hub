package com.g01.incident.foundation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g01.incident.foundation.Models.LocalRuleChange;
import com.g01.incident.mapper.LocalRuleMapper;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import com.g01.incident.service.rule.LocalRuleEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 本地规则评分配置服务：支持查询与管理员修改资产重要度基础分及信号词加分档位，
 * 修改与管理审计（{@code sys_admin_audit_log}）同事务提交。
 */
@Service
public class LocalRuleService {

    private static final Logger log = LoggerFactory.getLogger(LocalRuleService.class);
    private static final long SINGLETON_ID = 1L;

    private final LocalRuleMapper localRule;
    private final ObjectMapper json;
    private final AdminAudit audit;
    private final PreviewAssessmentCache previewCache;

    public LocalRuleService(LocalRuleMapper localRule, ObjectMapper json, AdminAudit audit,
                            PreviewAssessmentCache previewCache) {
        this.localRule = localRule;
        this.json = json;
        this.audit = audit;
        this.previewCache = previewCache;
    }

    @Transactional(readOnly = true)
    public LocalRuleEngine.Config get() {
        return load(false);
    }

    /** 供评估引擎调用：若数据库尚未初始化配置表或读取异常，自动回退默认规则，不阻断上报与复评。 */
    public LocalRuleEngine.Config getForEvaluation() {
        try {
            return load(false);
        } catch (DataAccessException ex) {
            log.warn("读取本地规则评分配置失败，回退默认规则: {}", ex.getMessage());
            return LocalRuleEngine.defaultConfig();
        }
    }

    @Transactional
    public LocalRuleEngine.Config update(LocalRuleChange input) {
        LocalRuleEngine.Config candidate = new LocalRuleEngine.Config(
                input.assetScores().stream()
                        .map(a -> new LocalRuleEngine.AssetScore(a.criticality(), a.score()))
                        .toList(),
                input.signalTiers().stream()
                        .map(t -> new LocalRuleEngine.SignalTier(
                                t.bonus(), t.keywords(), t.affectedScope(), t.rootCauseGuess(), t.mitigationSteps()))
                        .toList()
        );
        LocalRuleEngine.Config next = LocalRuleEngine.validateAndNormalize(candidate);
        LocalRuleEngine.Config before = load(true);
        if (before.equals(next)) {
            return next;
        }
        String payload = serialize(next);
        localRule.upsert(SINGLETON_ID, payload);
        audit.localRule(before, next);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    previewCache.clear();
                }
            });
        } else {
            previewCache.clear();
        }
        return next;
    }

    private LocalRuleEngine.Config load(boolean lock) {
        String payload = localRule.config(SINGLETON_ID, lock);
        if (payload == null || payload.isBlank()) {
            return LocalRuleEngine.defaultConfig();
        }
        try {
            LocalRuleEngine.Config parsed = json.readValue(payload, LocalRuleEngine.Config.class);
            return LocalRuleEngine.validateAndNormalize(parsed);
        } catch (Exception ex) {
            log.warn("本地规则配置 JSON 解析异常，回退默认配置: {}", ex.getMessage());
            return LocalRuleEngine.defaultConfig();
        }
    }

    private String serialize(LocalRuleEngine.Config config) {
        try {
            return json.writeValueAsString(config);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("本地规则配置序列化失败", ex);
        }
    }
}
