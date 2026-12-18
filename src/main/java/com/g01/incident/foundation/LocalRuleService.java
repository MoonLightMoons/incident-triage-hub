package com.g01.incident.foundation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g01.incident.foundation.Models.LocalRuleChange;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import com.g01.incident.service.rule.LocalRuleEngine;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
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

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AdminAudit audit;
    private final PreviewAssessmentCache previewCache;

    public LocalRuleService(JdbcTemplate db, ObjectMapper json, AdminAudit audit,
                            PreviewAssessmentCache previewCache) {
        this.db = db;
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
        db.update("""
                INSERT INTO biz_local_scoring_rule (id, config_json, updated_at)
                VALUES (?, CAST(? AS JSON), UTC_TIMESTAMP(6))
                ON DUPLICATE KEY UPDATE config_json = VALUES(config_json), updated_at = UTC_TIMESTAMP(6)
                """, SINGLETON_ID, payload);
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
        List<String> rows = db.query(
                "SELECT config_json FROM biz_local_scoring_rule WHERE id = ?" + (lock ? " FOR UPDATE" : ""),
                (rs, rowNum) -> rs.getString("config_json"),
                SINGLETON_ID
        );
        if (rows.isEmpty() || rows.get(0) == null || rows.get(0).isBlank()) {
            return LocalRuleEngine.defaultConfig();
        }
        try {
            LocalRuleEngine.Config parsed = json.readValue(rows.get(0), LocalRuleEngine.Config.class);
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
