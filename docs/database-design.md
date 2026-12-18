# T12｜数据库设计说明（database-design）

本系统（Incident Triage Hub，事件分级与影响评估助手）使用 **MySQL 8.0.46**（InnoDB 引擎、`utf8mb4` / `utf8mb4_0900_ai_ci`），共设计 **11 张核心数据表**，建表与演示初始化脚本统一汇总为 [sql/schema.sql](../sql/schema.sql) 与 [sql/seed.sql](../sql/seed.sql) 两个文件，可在空库一次执行成功且演示脚本支持幂等重跑。

---

## 1. 全局设计约定

1. **统一时间精度与时区**：所有时间列均采用 `DATETIME(6)` 并以 **UTC** 存储，连接串使用 `serverTimezone=UTC`，应用层序列化输出带时区 ISO 8601 字符串，由前端按浏览器本地时区展示。
2. **主键与删除策略**：业务表主键均为 `BIGINT UNSIGNED AUTO_INCREMENT`（两张全局单行配置表固定主键 `id = 1`）。工单、评估、处置记录、状态日志及管理审计**均不提供物理删除入口**，所有外键**禁止 `ON DELETE CASCADE`**，防止误删审计链路。
3. **防循环外键设计**：`biz_incident.reference_assessment_id` 指向本次定级所引用的评估记录，但不对其建立物理外键（否则会与 `biz_ai_assessment.incident_id -> biz_incident.id` 构成外键环），归属一致性由服务端在认领定级事务内强校验。
4. **并发与防重约束**：
   - 工单防重：`biz_incident.dedup_key` 唯一索引（`SHA-256(reporterId | assetId | normalizedTitle | utcMinute)`），防止短时间内重复上报。
   - 乐观锁：`biz_incident.version` 配合条件更新 `WHERE id = ? AND status = ? AND version = ?`，防止并发抢单与状态覆盖。
   - 敏感凭据：`sys_user.password_hash` 使用 BCrypt 存储；`biz_llm_config.api_key` 使用 AES-256-GCM 密文（`enc:v1:` 前缀）存储。

---

## 2. 实体关系图（ER 图）

```mermaid
erDiagram
    sys_user ||--o{ biz_incident : "上报(reporter_id)"
    sys_user ||--o{ biz_incident : "负责(assignee_id)"
    biz_asset ||--o{ biz_incident : "关联资产(asset_id)"
    biz_incident ||--o{ biz_ai_assessment : "评估记录(incident_id)"
    biz_incident ||--o{ biz_incident_action : "处置记录(incident_id)"
    biz_incident ||--o{ biz_incident_status_log : "状态日志(incident_id)"
    biz_incident ||--o{ biz_ai_discussion : "AI多轮讨论(incident_id)"
    biz_ai_assessment ||--o{ biz_ai_discussion : "产出评估(assessment_id)"
    sys_user ||--o{ biz_incident_action : "执行人(operator_id)"
    sys_user ||--o{ biz_incident_status_log : "操作人(operator_id)"
    sys_user ||--o{ biz_ai_discussion : "讨论发起人(operator_id)"
    sys_user ||--o{ sys_admin_audit_log : "审计操作者(operator_id)"

    sys_user {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar real_name
        varchar role
        tinyint status
        int token_version
    }

    biz_asset {
        bigint id PK
        varchar asset_code UK
        varchar asset_name
        varchar category
        tinyint criticality
        int sla_response_min
        tinyint status
    }

    biz_severity_rule {
        bigint id PK
        varchar severity_code UK
        varchar severity_name
        tinyint score_min
        tinyint score_max
        int sla_resolve_hours
    }

    biz_local_scoring_rule {
        bigint id PK
        json config_json
        datetime updated_at
    }

    biz_llm_config {
        bigint id PK
        tinyint enabled
        varchar base_url
        varchar api_key
        varchar model_name
        decimal temperature
        int max_tokens
    }

    biz_incident {
        bigint id PK
        varchar incident_no UK
        varchar dedup_key UK
        bigint asset_id FK
        bigint reporter_id FK
        bigint assignee_id FK
        varchar ai_severity
        tinyint impact_score
        varchar final_severity
        bigint reference_assessment_id
        varchar status
        int version
    }

    biz_ai_assessment {
        bigint id PK
        bigint incident_id FK
        varchar engine_type
        varchar model_name
        varchar suggested_severity
        tinyint impact_score
        tinyint is_adopted
        int latency_ms
    }

    biz_incident_action {
        bigint id PK
        bigint incident_id FK
        bigint operator_id FK
        varchar action_type
        varchar action_detail
        int cost_minutes
        varchar verify_method
        varchar expected_result
    }

    biz_incident_status_log {
        bigint id PK
        bigint incident_id FK
        varchar from_status
        varchar to_status
        bigint operator_id FK
        varchar remark
    }

    biz_ai_discussion {
        bigint id PK
        bigint incident_id FK
        varchar role
        bigint operator_id FK
        varchar content
        bigint assessment_id FK
        varchar engine_type
    }

    sys_admin_audit_log {
        bigint id PK
        bigint operator_id FK
        varchar target_type
        bigint target_id
        varchar action
        json before_json
        json after_json
        varchar request_id
    }
```

> [!NOTE]
> `biz_severity_rule`、`biz_local_scoring_rule`、`biz_llm_config` 为系统规则与配置字典表，在运行期由评估引擎按当前值读取并把评估结论快照写入 `biz_ai_assessment` 与 `biz_incident`，后续修改规则不会改写历史工单快照，因此与工单表不建立物理外键。

---

## 3. 表结构详细说明

### 3.1 `sys_user`（系统用户账号表）

支撑三类角色（`REPORTER` 上报人、`ANALYST` 评估师、`ADMIN` 管理员）的认证与授权管理。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `username` | `VARCHAR(32)` | 否 | — | 登录名（统一小写存储，全局唯一） |
| `password_hash` | `VARCHAR(100)` | 否 | — | BCrypt 密码摘要（严禁明文） |
| `real_name` | `VARCHAR(64)` | 否 | — | 真实姓名 |
| `role` | `VARCHAR(16)` | 否 | — | 角色：`REPORTER` / `ANALYST` / `ADMIN` |
| `department` | `VARCHAR(100)` | 是 | `NULL` | 所属部门 |
| `phone` | `VARCHAR(32)` | 是 | `NULL` | 联系电话 |
| `status` | `TINYINT` | 否 | `1` | 账号状态：`1` 启用 / `0` 停用 |
| `token_version` | `INT` | 否 | `0` | 令牌版本号，改密或停用时递增以令既有 JWT 立即失效 |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |
| `updated_at` | `DATETIME(6)` | 否 | — | 更新时间（UTC） |

- **索引与约束**：
  - `PRIMARY KEY (id)`、`UNIQUE KEY uk_sys_user_username (username)`
  - `KEY idx_sys_user_role_status (role, status)`（加速角色筛选与管理员保护统计）
  - `CHECK`: `ck_sys_user_role`、`ck_sys_user_status`

---

### 3.2 `biz_asset`（业务资产目录表）

维护学校/企业各信息系统与基础设施资产，提供资产重要度（1–5）与响应 SLA 基准。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `asset_code` | `VARCHAR(32)` | 否 | — | 资产编码（全局唯一，创建后不可修改） |
| `asset_name` | `VARCHAR(100)` | 否 | — | 资产名称 |
| `category` | `VARCHAR(64)` | 否 | — | 资产类别（如统一认证、教务、校园网） |
| `criticality` | `TINYINT` | 否 | — | 重要度 `1–5`，对应本地规则基础分与 AI 参考权重 |
| `owner_name` | `VARCHAR(64)` | 是 | `NULL` | 业务/运维负责人 |
| `sla_response_min` | `INT` | 否 | — | 响应时限（分钟，正整数） |
| `status` | `TINYINT` | 否 | `1` | 状态：`1` 启用 / `0` 停用（停用仅拦截新提单，不影响历史工单） |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |
| `updated_at` | `DATETIME(6)` | 否 | — | 更新时间（UTC） |

- **索引与约束**：
  - `PRIMARY KEY (id)`、`UNIQUE KEY uk_biz_asset_code (asset_code)`
  - `KEY idx_biz_asset_category_status (category, status)`
  - `CHECK`: `criticality BETWEEN 1 AND 5`、`sla_response_min > 0`、`status IN (0, 1)`

---

### 3.3 `biz_severity_rule`（故障分级规则字典表）

定义 `P0`–`P3` 四档分级标准、影响分区间、解决 SLA 与 AI 提示词。四档区间在服务层锁定整表校验，保证连续、无重叠、完整覆盖 `0–100`。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `severity_code` | `VARCHAR(4)` | 否 | — | 等级编码：`P0` / `P1` / `P2` / `P3` |
| `severity_name` | `VARCHAR(32)` | 否 | — | 等级名称（灾难级、严重级、较重级、一般级） |
| `score_min` | `TINYINT UNSIGNED` | 否 | — | 影响分下界（含） |
| `score_max` | `TINYINT UNSIGNED` | 否 | — | 影响分上界（含） |
| `sla_resolve_hours` | `INT` | 否 | — | 解决时限（小时，正整数） |
| `ai_prompt_hint` | `VARCHAR(500)` | 是 | `NULL` | 注入给大模型的定级标准说明 |
| `updated_at` | `DATETIME(6)` | 否 | — | 更新时间（UTC） |

- **索引与约束**：`UNIQUE KEY uk_biz_severity_rule_code (severity_code)`；`CHECK` 校验编码枚举、分数区间与 SLA 正整数。

---

### 3.4 `biz_incident`（故障工单主表）

核心业务单据表，承载完整 6 状态主流程（`PENDING_TRIAGE → TRIAGED → IN_PROGRESS → PENDING_VERIFY → RESOLVED → CLOSED`）及 2 个异常终态（`REJECTED`、`CANCELLED`）。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `incident_no` | `VARCHAR(32)` | 否 | — | 对人可读工单号（如 `INC20260101-E1A1A`，全局唯一） |
| `title` | `VARCHAR(120)` | 否 | — | 故障标题 |
| `description` | `VARCHAR(4000)` | 否 | — | 故障详细描述 |
| `asset_id` | `BIGINT UNSIGNED` | 否 | — | 关联资产 ID（外键 `biz_asset.id`） |
| `reporter_id` | `BIGINT UNSIGNED` | 否 | — | 上报人 ID（外键 `sys_user.id`） |
| `assignee_id` | `BIGINT UNSIGNED` | 是 | `NULL` | 当前负责评估师 ID（外键 `sys_user.id`） |
| `ai_severity` | `VARCHAR(4)` | 是 | `NULL` | 首次评估/定级快照建议等级 |
| `impact_score` | `TINYINT UNSIGNED` | 是 | `NULL` | 首次评估/定级快照影响分（0–100） |
| `final_severity` | `VARCHAR(4)` | 是 | `NULL` | 评估师人工确认的最终等级 |
| `reference_assessment_id` | `BIGINT UNSIGNED` | 是 | `NULL` | 定级所引用的 `biz_ai_assessment.id` |
| `triage_reason` | `VARCHAR(500)` | 是 | `NULL` | 人工改级理由（最终等级与参考评估不一致时必填） |
| `status` | `VARCHAR(20)` | 否 | — | 工单当前状态（8 枚举值） |
| `dedup_key` | `VARCHAR(64)` | 否 | — | 同分钟同人同资产同标题防重摘要（全局唯一） |
| `version` | `INT` | 否 | `0` | 乐观锁版本号，每次成功更新/流转 +1 |
| `occurred_at` | `DATETIME(6)` | 否 | — | 故障发生时间（UTC） |
| `created_at` | `DATETIME(6)` | 否 | — | 受理创建时间（UTC） |
| `resolved_at` | `DATETIME(6)` | 是 | `NULL` | 上报人验证通过时间（UTC，用于计算平均恢复时长） |
| `updated_at` | `DATETIME(6)` | 否 | — | 最后更新时间（UTC） |

- **索引与外键**：
  - `UNIQUE KEY uk_biz_incident_no (incident_no)`、`UNIQUE KEY uk_biz_incident_dedup (dedup_key)`
  - `KEY idx_biz_incident_reporter (reporter_id, created_at, id)`（上报人工作台分页）
  - `KEY idx_biz_incident_assignee (assignee_id, created_at, id)`（评估师负责工单分页）
  - `KEY idx_biz_incident_status (status, created_at, id)`（待分诊/待归档状态队列）
  - `KEY idx_biz_incident_asset (asset_id, created_at)`（高风险资产报表聚合）
  - `KEY idx_biz_incident_stats (created_at, final_severity, status)`（等级分布与定级一致率统计）
  - 外键：`fk_biz_incident_asset`、`fk_biz_incident_reporter`、`fk_biz_incident_assignee`

---

### 3.5 `biz_ai_assessment`（AI / 本地规则评估记录表）

记录每张工单的首次评估、手工复评以及多轮 AI 研判讨论生成的结构化评估快照。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `incident_id` | `BIGINT UNSIGNED` | 否 | — | 所属工单（外键 `biz_incident.id`） |
| `engine_type` | `VARCHAR(20)` | 否 | — | `LLM_API`（外部大模型）/ `RULE_FALLBACK`（本地规则兜底） |
| `model_name` | `VARCHAR(64)` | 是 | `NULL` | 外部模型名称（本地规则时为 `NULL`） |
| `suggested_severity` | `VARCHAR(4)` | 否 | — | 建议等级（`P0`–`P3`） |
| `impact_score` | `TINYINT UNSIGNED` | 否 | — | 影响分（`0–100`） |
| `affected_scope` | `VARCHAR(1000)` | 是 | `NULL` | 影响范围分析 |
| `root_cause_guess` | `VARCHAR(1000)` | 是 | `NULL` | 根因推测（线索不足标“待确认”） |
| `mitigation_steps` | `VARCHAR(2000)` | 是 | `NULL` | 处置建议（支持 Markdown） |
| `is_adopted` | `TINYINT` | 否 | `0` | 是否被人工定级引用且等级一致（`1` 是 / `0` 否） |
| `latency_ms` | `INT` | 否 | — | 本次评估耗时（毫秒） |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |

- **索引与约束**：`KEY idx_biz_ai_assessment_incident (incident_id, created_at, id)`；外键 `fk_biz_ai_assessment_incident`；`CHECK` 约束引擎枚举与分数上限 `<= 100`。

---

### 3.6 `biz_incident_action`（应急处置记录表）

记录处理过程中的排查（`DIAGNOSE`）、缓解（`MITIGATE`）、修复（`REPAIR`）与通知（`NOTIFY`）动作；其中提请验证与写入 `REPAIR` 记录同事务提交。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `incident_id` | `BIGINT UNSIGNED` | 否 | — | 所属工单（外键 `biz_incident.id`） |
| `operator_id` | `BIGINT UNSIGNED` | 否 | — | 执行处置的操作人（外键 `sys_user.id`） |
| `action_type` | `VARCHAR(16)` | 否 | — | `DIAGNOSE` / `MITIGATE` / `REPAIR` / `NOTIFY` |
| `action_detail` | `VARCHAR(2000)` | 否 | — | 处置详情或修复总结 |
| `cost_minutes` | `INT` | 是 | `NULL` | 耗时（分钟，非负整数） |
| `verify_method` | `VARCHAR(1000)` | 是 | `NULL` | 验证方法（提请验证时必填） |
| `expected_result` | `VARCHAR(1000)` | 是 | `NULL` | 预期验证结果（提请验证时必填） |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |

- **索引与约束**：`KEY idx_biz_incident_action_incident (incident_id, created_at, id)`；外键 `fk_biz_incident_action_incident`、`fk_biz_incident_action_operator`；`CHECK` 约束类型枚举与非负耗时。

---

### 3.7 `biz_incident_status_log`（工单状态变更日志表）

只追加记录工单的每一次合法状态迁移，与业务更新在同一数据库事务内提交或回滚。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `incident_id` | `BIGINT UNSIGNED` | 否 | — | 所属工单（外键 `biz_incident.id`） |
| `from_status` | `VARCHAR(20)` | 是 | `NULL` | 变更前状态（建单首条为 `NULL`） |
| `to_status` | `VARCHAR(20)` | 否 | — | 变更后目标状态 |
| `operator_id` | `BIGINT UNSIGNED` | 否 | — | 执行流转的操作人（外键 `sys_user.id`） |
| `remark` | `VARCHAR(500)` | 是 | `NULL` | 流转备注、改级理由、打回/驳回/撤回原因 |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |

- **索引与约束**：`KEY idx_biz_incident_status_log_incident (incident_id, created_at, id)`；外键 `fk_biz_status_log_incident`、`fk_biz_status_log_operator`。

---

### 3.8 `biz_local_scoring_rule`（本地规则评分配置表）

单行配置表（`id = 1`），保存管理员可在线调整的资产重要度 1–5 基础分和故障信号词加分档位。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | — | 固定主键 `1`（`CHECK (id = 1)`） |
| `config_json` | `JSON` | 否 | — | 包含 `assetScores` 与 `signalTiers` 的完整规则 JSON |
| `updated_at` | `DATETIME(6)` | 否 | — | 更新时间（UTC） |

---

### 3.9 `biz_llm_config`（外部 LLM 动态配置表）

单行配置表（`id = 1`），支持管理员热更新 OpenAI 兼容模型地址、模型名、采样温度、最大 Token、超时及自定义提示词；表为空时自动继承环境变量基线。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | — | 固定主键 `1`（`CHECK (id = 1)`） |
| `enabled` | `TINYINT` | 否 | `0` | `1` 启用外部大模型 / `0` 禁用（走本地规则） |
| `base_url` | `VARCHAR(255)` | 否 | `''` | OpenAI 兼容接口地址（含版本路径） |
| `api_key` | `VARCHAR(1024)` | 否 | `''` | AES-256-GCM 密文存储（`enc:v1:...`），接口永不回显明文 |
| `model_name` | `VARCHAR(128)` | 否 | `''` | 模型名称 |
| `temperature` | `DECIMAL(3,2)` | 否 | `0.30` | 采样温度（`0.00–2.00`） |
| `max_tokens` | `INT` | 是 | `NULL` | 最大输出 Token（可空，默认不限制） |
| `connect_timeout_ms` | `INT` | 否 | `3000` | 连接超时（毫秒，正整数） |
| `read_timeout_ms` | `INT` | 否 | `15000` | 读取超时（毫秒，正整数） |
| `system_prompt` | `VARCHAR(4000)` | 否 | `''` | 自定义系统提示词（留空用默认运维专家角色） |
| `updated_at` | `DATETIME(6)` | 否 | — | 更新时间（UTC） |

---

### 3.10 `biz_ai_discussion`（工单 AI 多轮研判讨论记录表）

持久化评估师/管理员与 AI 针对同一工单的多轮上下文讨论（支持 SSE 实时流式 Markdown 输出），并可关联该轮同步生成的 `biz_ai_assessment` 记录。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `incident_id` | `BIGINT UNSIGNED` | 否 | — | 所属工单（外键 `biz_incident.id`） |
| `role` | `VARCHAR(16)` | 否 | — | 消息角色：`USER` / `ASSISTANT` |
| `operator_id` | `BIGINT UNSIGNED` | 否 | — | 发起讨论的评估师或管理员（外键 `sys_user.id`） |
| `content` | `VARCHAR(4000)` | 否 | — | 提问内容或 AI 输出的 Markdown 研判正文 |
| `assessment_id` | `BIGINT UNSIGNED` | 是 | `NULL` | 本轮同步生成的评估 ID（外键 `biz_ai_assessment.id`） |
| `engine_type` | `VARCHAR(20)` | 是 | `NULL` | `LLM_API` / `RULE_FALLBACK` |
| `model_name` | `VARCHAR(128)` | 是 | `NULL` | 本轮调用的模型名称 |
| `latency_ms` | `INT` | 是 | `NULL` | 本轮耗时（毫秒） |
| `created_at` | `DATETIME(6)` | 否 | — | 创建时间（UTC） |

- **索引与约束**：`KEY idx_biz_ai_discussion_incident (incident_id, created_at, id)`；外键关联工单、用户与评估记录。

---

### 3.11 `sys_admin_audit_log`（管理变更审计表）

只追加记录管理员对用户、资产、分级规则、本地评分规则和 LLM 配置的变更前后脱敏快照，与管理写操作同事务提交（审计失败则整体回滚）。

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | 否 | 自增 | 主键 |
| `operator_id` | `BIGINT UNSIGNED` | 否 | — | 操作管理员 ID（外键 `sys_user.id`） |
| `target_type` | `VARCHAR(16)` | 否 | — | `USER` / `ASSET` / `SEVERITY_RULE` / `LOCAL_RULE` / `LLM_CONFIG` |
| `target_id` | `BIGINT UNSIGNED` | 否 | — | 目标记录主键 |
| `action` | `VARCHAR(8)` | 否 | — | `CREATE` / `UPDATE` |
| `before_json` | `JSON` | 是 | `NULL` | 变更前脱敏快照（仅 `CREATE` 资产为 `NULL`） |
| `after_json` | `JSON` | 否 | — | 变更后脱敏快照（绝不包含密码、Token 或明文密钥） |
| `request_id` | `VARCHAR(64)` | 否 | — | 关联请求追踪 ID |
| `created_at` | `DATETIME(6)` | 否 | — | 审计时间（UTC） |

- **索引与约束**：`KEY idx_audit_target (target_type, target_id, created_at, id)`、`KEY idx_audit_request (request_id)`；外键 `fk_audit_operator`；`CHECK` 约束 `ck_audit_target` 与 `ck_audit_action`。

---

## 4. 初始化与种子数据规模

在全新空库顺序执行以下两条命令即可完成初始化（全部演示账号统一演示口令见 [sql/seed.sql](../sql/seed.sql) 头部注释，仅限开发与演示环境）：

```sql
SOURCE sql/schema.sql;
SOURCE sql/seed.sql;
```

执行完成后各主要表数据量如下（均满足每张主要业务/主数据表 ≥ 10 条数据要求，且保留 `[2026-01-01 01:00:00Z, 02:00:00Z)` 验收统计窗口可复算基线）：

| 数据表 | 角色/分类 | 种子记录数 | 说明 |
| --- | --- | --- | --- |
| `sys_user` | 用户表 | **10** | 4 上报人（`r1`–`r4`）、4 评估师（`a1`–`a4`）、2 管理员（`m1`–`m2`） |
| `biz_asset` | 主数据表 | **10** | 8 项启用资产 + 2 项停用资产（`AST-003`、`AST-010`） |
| `biz_incident` | 业务单据表 | **12** | 覆盖全部 8 种状态与统计窗口边界样本 |
| `biz_ai_assessment` | 评估记录表 | **13** | 含单工单多条历史评估与采纳标记样本 |
| `biz_incident_action` | 处理记录表 | **15** | 覆盖 `DIAGNOSE`、`MITIGATE`、`REPAIR`、`NOTIFY` 全部 4 种动作 |
| `biz_incident_status_log` | 状态日志表 | **34** | 与 12 张工单完整流转路径一一对应 |
| `biz_severity_rule` | 规则字典表 | 4 | P0–P3 连续覆盖 0–100 分 |
| `biz_local_scoring_rule` | 本地规则配置 | 1 | 默认资产基础分 + 3 档信号词加分配置 |
