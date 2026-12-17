-- =====================================================================
-- 增量升级脚本：新增外部 LLM 动态配置表与 AI 多轮研判讨论表，并扩展管理审计约束
-- 适用于已有数据库，保留全部既有业务数据。
-- =====================================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS biz_llm_config (
    id                 BIGINT UNSIGNED NOT NULL COMMENT '固定主键 1',
    enabled            TINYINT         NOT NULL DEFAULT 0 COMMENT '1=启用外部LLM 0=禁用（走本地规则）',
    base_url           VARCHAR(255)    NOT NULL DEFAULT '' COMMENT 'OpenAI 兼容服务地址（含版本路径）',
    api_key            VARCHAR(1024)   NOT NULL DEFAULT '' COMMENT '访问密钥（AES-256-GCM 密文存储，接口不回显明文）',
    model_name         VARCHAR(128)    NOT NULL DEFAULT '' COMMENT '模型名称',
    temperature        DECIMAL(3, 2)   NOT NULL DEFAULT 0.30 COMMENT '采样温度 0.00-2.00',
    max_tokens         INT                      DEFAULT NULL COMMENT '最大输出 token 数（可空，默认不限制）',
    connect_timeout_ms INT             NOT NULL DEFAULT 3000 COMMENT '连接超时（毫秒）',
    read_timeout_ms    INT             NOT NULL DEFAULT 15000 COMMENT '读取超时（毫秒）',
    system_prompt      VARCHAR(4000)   NOT NULL DEFAULT '' COMMENT '自定义系统提示词（留空用默认提示）',
    updated_at         DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT ck_llm_config_singleton CHECK (id = 1),
    CONSTRAINT ck_llm_config_enabled CHECK (enabled IN (0, 1)),
    CONSTRAINT ck_llm_config_temp CHECK (temperature >= 0.00 AND temperature <= 2.00),
    CONSTRAINT ck_llm_config_timeout CHECK (connect_timeout_ms > 0 AND read_timeout_ms > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '外部 LLM 动态配置';

CREATE TABLE IF NOT EXISTS biz_ai_discussion (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    incident_id   BIGINT UNSIGNED NOT NULL COMMENT '所属工单',
    role          VARCHAR(16)     NOT NULL COMMENT 'USER / ASSISTANT',
    operator_id   BIGINT UNSIGNED NOT NULL COMMENT '发起讨论的评估师或管理员',
    content       VARCHAR(4000)   NOT NULL COMMENT '讨论内容',
    assessment_id BIGINT UNSIGNED          DEFAULT NULL COMMENT '本轮同步生成的新评估 ID（可空）',
    engine_type   VARCHAR(20)              DEFAULT NULL COMMENT 'LLM_API / RULE_FALLBACK',
    model_name    VARCHAR(128)             DEFAULT NULL COMMENT '本次使用的模型名称',
    latency_ms    INT                      DEFAULT NULL COMMENT '本轮耗时（毫秒）',
    created_at    DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_biz_ai_discussion_incident (incident_id, created_at, id),
    CONSTRAINT fk_biz_ai_discussion_incident FOREIGN KEY (incident_id) REFERENCES biz_incident (id),
    CONSTRAINT fk_biz_ai_discussion_operator FOREIGN KEY (operator_id) REFERENCES sys_user (id),
    CONSTRAINT fk_biz_ai_discussion_assessment FOREIGN KEY (assessment_id) REFERENCES biz_ai_assessment (id),
    CONSTRAINT ck_biz_ai_discussion_role CHECK (role IN ('USER', 'ASSISTANT'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '工单 AI 多轮研判讨论记录';

-- 扩展管理审计表的 target_type 约束以支持 LOCAL_RULE 与 LLM_CONFIG
SET @has_ck = (
    SELECT COUNT(*)
    FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_admin_audit_log'
      AND CONSTRAINT_NAME = 'ck_audit_target'
);
SET @drop_sql = IF(@has_ck > 0, 'ALTER TABLE sys_admin_audit_log DROP CHECK ck_audit_target', 'SELECT 1');
PREPARE stmt FROM @drop_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE biz_llm_config
    MODIFY COLUMN api_key VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '访问密钥（AES-256-GCM 密文存储，接口不回显明文）';

ALTER TABLE sys_admin_audit_log
    ADD CONSTRAINT ck_audit_target CHECK (target_type IN ('USER', 'ASSET', 'SEVERITY_RULE', 'LOCAL_RULE', 'LLM_CONFIG'));
