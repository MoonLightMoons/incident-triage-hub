package com.g01.incident.foundation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.g01.incident.common.context.RequestContext;
import com.g01.incident.foundation.Models.*;
import com.g01.incident.security.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(propagation = Propagation.MANDATORY)
public class AdminAudit {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public AdminAudit(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public void user(User before, User after) {
        append("USER", after.id(), before, after, "role", "status");
    }

    public void asset(Asset before, Asset after) {
        append("ASSET", after.id(), before, after, "assetCode", "assetName", "category",
                "criticality", "ownerName", "slaResponseMin", "status");
    }

    public void rule(Rule before, Rule after) {
        append("SEVERITY_RULE", after.id(), before, after, "severityName", "scoreMin",
                "scoreMax", "slaResolveHours", "aiPromptHint");
    }

    public void localRule(Object before, Object after) {
        append("LOCAL_RULE", 1L, before, after, "assetScores", "signalTiers");
    }

    /** 记录 LLM 配置变更审计（仅记录脱敏视图，严禁写入明文 API Key）。 */
    public void llmConfig(LlmConfigView before, LlmConfigView after) {
        append("LLM_CONFIG", 1L, before, after, "enabled", "baseUrl", "apiKeyConfigured",
                "modelName", "temperature", "maxTokens", "connectTimeoutMs", "readTimeoutMs", "systemPrompt");
    }

    private void append(String type, long id, Object before, Object after, String... fields) {
        ObjectNode next = json.valueToTree(after);
        next.retain(fields);
        ObjectNode previous = null;
        if (before != null) {
            previous = json.valueToTree(before);
            previous.retain(fields);
            for (String field : fields) {
                if (previous.path(field).equals(next.path(field))) {
                    previous.remove(field);
                    next.remove(field);
                }
            }
            if (next.isEmpty()) return;
        }
        try {
            int rows = db.update("""
                    INSERT INTO sys_admin_audit_log
                    (operator_id,target_type,target_id,action,before_json,after_json,request_id,created_at)
                    VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6))
                    """, UserContext.currentUserId(), type, id, before == null ? "CREATE" : "UPDATE",
                    previous == null ? null : previous.toString(), next.toString(), RequestContext.currentRequestId());
            if (rows != 1) throw new IllegalStateException("审计记录未写入");
        } catch (org.springframework.dao.DataAccessException ex) {
            // 审计表的唯一键异常也必须映射为 50000。
            throw new IllegalStateException("审计记录写入失败", ex);
        }
    }
}
