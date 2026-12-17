-- =====================================================================
-- T12 事件分级与影响评估助手 —— 数据库建表脚本（空库初始化）
-- 目标库：MySQL 8.0.46   字符集：utf8mb4
--
-- 约定（与《系统设计方案》§2 一致）：
--   1. 所有时间列统一存储 UTC，精度 DATETIME(6)；
--   2. 主键均为数据库自增正整数；工单不提供物理删除入口；
--   3. 表间外键一律禁止 ON DELETE CASCADE，防止误删审计轨迹；
--   4. 业务唯一键通过唯一索引兜底，不允许仅靠应用层校验。
--
-- 警告：脚本顶部含 DROP TABLE，仅适用于开发重置或全新空库初始化。
--       生产环境部署请移除 DROP 段，或直接在全新实例上执行。
--
-- 执行顺序：schema.sql → seed.sql（仅 dev/demo）
-- =====================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS sys_admin_audit_log;
DROP TABLE IF EXISTS biz_ai_discussion;
DROP TABLE IF EXISTS biz_llm_config;
DROP TABLE IF EXISTS biz_local_scoring_rule;
DROP TABLE IF EXISTS biz_incident_status_log;
DROP TABLE IF EXISTS biz_incident_action;
DROP TABLE IF EXISTS biz_ai_assessment;
DROP TABLE IF EXISTS biz_incident;
DROP TABLE IF EXISTS biz_severity_rule;
DROP TABLE IF EXISTS biz_asset;
DROP TABLE IF EXISTS sys_user;

SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- 1. sys_user 系统用户账号【成员 A 主责】
--    token_version：改密或停用时原子递增，令既有 JWT 立即失效。
-- ---------------------------------------------------------------------
CREATE TABLE sys_user (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    username       VARCHAR(32)     NOT NULL COMMENT '登录名，小写存储，全局唯一',
    password_hash  VARCHAR(100)    NOT NULL COMMENT 'BCrypt 摘要，严禁明文',
    real_name      VARCHAR(64)     NOT NULL COMMENT '真实姓名',
    role           VARCHAR(16)     NOT NULL COMMENT 'REPORTER / ANALYST / ADMIN',
    department     VARCHAR(100)             DEFAULT NULL COMMENT '所属部门',
    phone          VARCHAR(32)              DEFAULT NULL COMMENT '联系电话',
    status         TINYINT         NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
    token_version  INT             NOT NULL DEFAULT 0 COMMENT '令牌版本号，递增即失效旧令牌',
    created_at     DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    updated_at     DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username),
    KEY idx_sys_user_role_status (role, status),
    CONSTRAINT ck_sys_user_role CHECK (role IN ('REPORTER', 'ANALYST', 'ADMIN')),
    CONSTRAINT ck_sys_user_status CHECK (status IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '系统用户账号';

-- ---------------------------------------------------------------------
-- 2. biz_asset 业务资产【成员 A 主责】
--    asset_code 创建后不可变更；停用仅拦截新提单，存量工单照常流转。
-- ---------------------------------------------------------------------
CREATE TABLE biz_asset (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    asset_code        VARCHAR(32)     NOT NULL COMMENT '资产编码，全局唯一且不可修改',
    asset_name        VARCHAR(100)    NOT NULL COMMENT '资产名称',
    category          VARCHAR(64)     NOT NULL COMMENT '资产类别',
    criticality       TINYINT         NOT NULL COMMENT '重要度 1-5，对应规则引擎基础分',
    owner_name        VARCHAR(64)              DEFAULT NULL COMMENT '负责人',
    sla_response_min  INT             NOT NULL COMMENT '响应时限（分钟，正整数）',
    status            TINYINT         NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
    created_at        DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    updated_at        DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_asset_code (asset_code),
    KEY idx_biz_asset_category_status (category, status),
    CONSTRAINT ck_biz_asset_criticality CHECK (criticality BETWEEN 1 AND 5),
    CONSTRAINT ck_biz_asset_sla CHECK (sla_response_min > 0),
    CONSTRAINT ck_biz_asset_status CHECK (status IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '业务资产（业务系统/基础设施）';

-- ---------------------------------------------------------------------
-- 3. biz_severity_rule 分级规则字典【成员 A 主责】
--    单行约束由 CHECK 保证；四档「连续、无重叠、完整覆盖 0-100」
--    属于跨行约束，必须由服务层在事务内锁定整表后统一校验。
-- ---------------------------------------------------------------------
CREATE TABLE biz_severity_rule (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    severity_code      VARCHAR(4)      NOT NULL COMMENT 'P0 / P1 / P2 / P3',
    severity_name      VARCHAR(32)     NOT NULL COMMENT '等级名称',
    score_min          TINYINT UNSIGNED NOT NULL COMMENT '影响分下界（含）',
    score_max          TINYINT UNSIGNED NOT NULL COMMENT '影响分上界（含）',
    sla_resolve_hours  INT             NOT NULL COMMENT '解决时限（小时，正整数）',
    ai_prompt_hint     VARCHAR(500)             DEFAULT NULL COMMENT 'AI 定级提示说明',
    updated_at         DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_severity_rule_code (severity_code),
    CONSTRAINT ck_biz_severity_rule_code CHECK (severity_code IN ('P0', 'P1', 'P2', 'P3')),
    CONSTRAINT ck_biz_severity_rule_score CHECK (score_min <= score_max AND score_max <= 100),
    CONSTRAINT ck_biz_severity_rule_sla CHECK (sla_resolve_hours > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '故障分级规则字典（P0-P3）';

-- ---------------------------------------------------------------------
-- 4. biz_incident 工单主表【成员 B 主责，A 仅汇总建表】
--    dedup_key：上报人 + 资产 + 规范化标题 + UTC 自然分钟 的摘要，唯一索引防空重。
--    reference_assessment_id 不建外键：与 biz_ai_assessment.incident_id 会构成环，
--    归属校验由服务层在事务内完成（见设计方案 §4 认领定级）。
-- ---------------------------------------------------------------------
CREATE TABLE biz_incident (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    incident_no              VARCHAR(32)     NOT NULL COMMENT '对人可读工单号，全局唯一',
    title                    VARCHAR(120)    NOT NULL COMMENT '故障标题',
    description              VARCHAR(4000)   NOT NULL COMMENT '故障描述',
    asset_id                 BIGINT UNSIGNED NOT NULL COMMENT '关联资产',
    reporter_id              BIGINT UNSIGNED NOT NULL COMMENT '上报人',
    assignee_id              BIGINT UNSIGNED          DEFAULT NULL COMMENT '当前处理人',
    ai_severity              VARCHAR(4)               DEFAULT NULL COMMENT '首次评估建议等级',
    impact_score             TINYINT UNSIGNED         DEFAULT NULL COMMENT '首次评估影响分 0-100',
    final_severity           VARCHAR(4)               DEFAULT NULL COMMENT '人工最终等级',
    reference_assessment_id  BIGINT UNSIGNED          DEFAULT NULL COMMENT '定级引用的评估记录',
    triage_reason            VARCHAR(500)             DEFAULT NULL COMMENT '人工改级理由',
    status                   VARCHAR(20)     NOT NULL COMMENT '工单状态',
    dedup_key                VARCHAR(64)     NOT NULL COMMENT '防重摘要（唯一）',
    version                  INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    occurred_at              DATETIME(6)     NOT NULL COMMENT '故障发生时间（UTC）',
    created_at               DATETIME(6)     NOT NULL COMMENT '受理创建时间（UTC）',
    resolved_at              DATETIME(6)              DEFAULT NULL COMMENT '验证通过时间（UTC）',
    updated_at               DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_incident_no (incident_no),
    UNIQUE KEY uk_biz_incident_dedup (dedup_key),
    KEY idx_biz_incident_reporter (reporter_id, created_at, id),
    KEY idx_biz_incident_assignee (assignee_id, created_at, id),
    KEY idx_biz_incident_status (status, created_at, id),
    KEY idx_biz_incident_asset (asset_id, created_at),
    KEY idx_biz_incident_stats (created_at, final_severity, status),
    CONSTRAINT fk_biz_incident_asset FOREIGN KEY (asset_id) REFERENCES biz_asset (id),
    CONSTRAINT fk_biz_incident_reporter FOREIGN KEY (reporter_id) REFERENCES sys_user (id),
    CONSTRAINT fk_biz_incident_assignee FOREIGN KEY (assignee_id) REFERENCES sys_user (id),
    CONSTRAINT ck_biz_incident_status CHECK (status IN ('PENDING_TRIAGE', 'TRIAGED', 'IN_PROGRESS',
                                                       'PENDING_VERIFY', 'RESOLVED', 'CLOSED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT ck_biz_incident_score CHECK (impact_score IS NULL OR impact_score <= 100)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '故障工单主表';

-- ---------------------------------------------------------------------
-- 5. biz_ai_assessment 评估记录【成员 C 主责】
--    复合索引 (incident_id, created_at, id) 支撑按单分页取历史；
--    按 created_at, id 升序的第一条即该工单首次评估。
-- ---------------------------------------------------------------------
CREATE TABLE biz_ai_assessment (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    incident_id        BIGINT UNSIGNED NOT NULL COMMENT '所属工单',
    engine_type        VARCHAR(20)     NOT NULL COMMENT 'LLM_API / RULE_FALLBACK',
    model_name         VARCHAR(64)              DEFAULT NULL COMMENT '外部模型标识',
    suggested_severity VARCHAR(4)      NOT NULL COMMENT '建议等级',
    impact_score       TINYINT UNSIGNED NOT NULL COMMENT '影响分 0-100',
    affected_scope     VARCHAR(1000)            DEFAULT NULL COMMENT '影响范围（线索不足填“待确认”）',
    root_cause_guess   VARCHAR(1000)            DEFAULT NULL COMMENT '根因推测（待确认）',
    mitigation_steps   VARCHAR(2000)            DEFAULT NULL COMMENT '处置建议',
    is_adopted         TINYINT         NOT NULL DEFAULT 0 COMMENT '被定级引用且等级一致则为 1',
    latency_ms         INT             NOT NULL COMMENT '评估耗时（毫秒）',
    created_at         DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_biz_ai_assessment_incident (incident_id, created_at, id),
    CONSTRAINT fk_biz_ai_assessment_incident FOREIGN KEY (incident_id) REFERENCES biz_incident (id),
    CONSTRAINT ck_biz_ai_assessment_engine CHECK (engine_type IN ('LLM_API', 'RULE_FALLBACK')),
    CONSTRAINT ck_biz_ai_assessment_score CHECK (impact_score <= 100)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'AI/规则评估记录';

-- ---------------------------------------------------------------------
-- 6. biz_incident_action 应急处置记录【成员 C 主责】
--    日常追加记录时 verify_method / expected_result 可为空；
--    由「提请验证」生成的 REPAIR 记录必须与其同时写入。
-- ---------------------------------------------------------------------
CREATE TABLE biz_incident_action (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    incident_id     BIGINT UNSIGNED NOT NULL COMMENT '所属工单',
    operator_id     BIGINT UNSIGNED NOT NULL COMMENT '操作者',
    action_type     VARCHAR(16)     NOT NULL COMMENT 'DIAGNOSE / MITIGATE / REPAIR / NOTIFY',
    action_detail   VARCHAR(2000)   NOT NULL COMMENT '处置详情',
    cost_minutes    INT                      DEFAULT NULL COMMENT '耗时（分钟，非负）',
    verify_method   VARCHAR(1000)            DEFAULT NULL COMMENT '验证方法',
    expected_result VARCHAR(1000)            DEFAULT NULL COMMENT '预期结果',
    created_at      DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_biz_incident_action_incident (incident_id, created_at, id),
    CONSTRAINT fk_biz_incident_action_incident FOREIGN KEY (incident_id) REFERENCES biz_incident (id),
    CONSTRAINT fk_biz_incident_action_operator FOREIGN KEY (operator_id) REFERENCES sys_user (id),
    CONSTRAINT ck_biz_incident_action_type CHECK (action_type IN ('DIAGNOSE', 'MITIGATE', 'REPAIR', 'NOTIFY')),
    CONSTRAINT ck_biz_incident_action_cost CHECK (cost_minutes IS NULL OR cost_minutes >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '应急处置记录';

-- ---------------------------------------------------------------------
-- 7. biz_incident_status_log 状态变更日志【成员 B 主责】
--    建单初始日志的 from_status 为 NULL；每次合法流转必须与业务写入同事务。
-- ---------------------------------------------------------------------
CREATE TABLE biz_incident_status_log (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    incident_id BIGINT UNSIGNED NOT NULL COMMENT '所属工单',
    from_status VARCHAR(20)              DEFAULT NULL COMMENT '原状态，建单首条为 NULL',
    to_status   VARCHAR(20)     NOT NULL COMMENT '目标状态',
    operator_id BIGINT UNSIGNED NOT NULL COMMENT '操作者',
    remark      VARCHAR(500)             DEFAULT NULL COMMENT '备注/原因',
    created_at  DATETIME(6)     NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_biz_incident_status_log_incident (incident_id, created_at, id),
    CONSTRAINT fk_biz_status_log_incident FOREIGN KEY (incident_id) REFERENCES biz_incident (id),
    CONSTRAINT fk_biz_status_log_operator FOREIGN KEY (operator_id) REFERENCES sys_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '工单状态变更日志';

-- 8. 本地规则评分配置（单行 JSON，保存资产重要度基础分与信号词加分档位）
CREATE TABLE IF NOT EXISTS biz_local_scoring_rule (
    id          BIGINT UNSIGNED NOT NULL COMMENT '固定主键 1',
    config_json JSON            NOT NULL COMMENT '资产重要度基础分与信号词档位配置',
    updated_at  DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT ck_local_scoring_singleton CHECK (id = 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '本地规则评分配置';

-- 9. 外部 LLM 动态配置（单行，管理员可在页面调整模型参数与提示词，密钥不回显）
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

-- 10. 工单 AI 多轮研判讨论记录（支持评估师结合上下文反复与 AI 讨论并可选生成新评估）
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

-- 11. 管理变更审计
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
    CONSTRAINT ck_audit_target CHECK (target_type IN ('USER','ASSET','SEVERITY_RULE','LOCAL_RULE','LLM_CONFIG')),
    CONSTRAINT ck_audit_action CHECK (
        (action='CREATE' AND target_type='ASSET' AND before_json IS NULL)
        OR (action='UPDATE' AND before_json IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理变更审计（仅追加）';
