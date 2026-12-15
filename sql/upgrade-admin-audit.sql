-- 已有七表库增量升级。保留现有业务数据，不回填历史操作。
CREATE TABLE IF NOT EXISTS sys_admin_audit_log (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    operator_id BIGINT UNSIGNED NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id BIGINT UNSIGNED NOT NULL,
    action VARCHAR(8) NOT NULL,
    before_json JSON NULL,
    after_json JSON NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_audit_target (target_type, target_id, created_at, id),
    KEY idx_audit_request (request_id),
    CONSTRAINT fk_audit_operator FOREIGN KEY (operator_id) REFERENCES sys_user(id),
    CONSTRAINT ck_audit_target CHECK (target_type IN ('USER','ASSET','SEVERITY_RULE')),
    CONSTRAINT ck_audit_action CHECK (
        (action='CREATE' AND target_type='ASSET' AND before_json IS NULL)
        OR (action='UPDATE' AND before_json IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理变更审计（仅追加）';
