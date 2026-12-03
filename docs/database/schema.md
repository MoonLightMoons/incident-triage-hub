# 数据库设计

依据[需求规格](../design/requirements.md)落实业务数据模型，事务边界见[系统设计](../design/architecture.md#4-状态机和事务)。

## 1. 数据模型（7 张表）

ID 为正整数自增主键。时间使用 UTC、微秒精度（DATETIME(6)）。外键不级联删除历史。

| 表 | 字段 | 关键约束 |
| --- | --- | --- |
| `sys_user` | `id, username, password_hash, real_name, role, department, phone, status, token_version, created_at, updated_at` | 用户名唯一；令牌版本初始 0，改密或停用递增；角色/状态索引。 |
| `biz_asset` | `id, asset_code, asset_name, category, criticality, owner_name, sla_response_min, status, created_at, updated_at` | 编码唯一，重要度 1–5，SLA 正整数；类别/状态索引。 |
| `biz_severity_rule` | `id, severity_code, severity_name, score_min, score_max, sla_resolve_hours, ai_prompt_hint, updated_at` | 等级编码唯一；校验 0 ≤ min ≤ max ≤ 100、SLA 正整数。 |
| `biz_incident` | `id, incident_no, title, description, asset_id, reporter_id, assignee_id, ai_severity, impact_score, final_severity, reference_assessment_id, triage_reason, status, dedup_key, version, occurred_at, created_at, resolved_at, updated_at` | 工单号、防重键分别唯一；资产、两责任人外键。建单时处理人、最终等级、参考评估及解决时间为空。定级验证评估属于本单。 |
| `biz_ai_assessment` | `id, incident_id, engine_type, model_name, suggested_severity, impact_score, affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at` | 工单外键；时间、ID 升序首条为首次评估。 |
| `biz_incident_action` | `id, incident_id, operator_id, action_type, action_detail, cost_minutes, verify_method, expected_result, created_at` | 工单、操作者外键；普通记录验证字段可空。 |
| `biz_incident_status_log` | `id, incident_id, from_status, to_status, operator_id, remark, created_at` | 工单、操作者外键；首条原状态 NULL。 |

三张明细表使用 `(incident_id, created_at, id)`。工单按 `reporter_id`、`assignee_id`、`status` 分别与 `(created_at,id)` 组成索引，报表使用 `(asset_id, created_at)`、`(created_at, final_severity, status)`。工单号随机段冲突有限重试，勿混淆防重键冲突。

`sql/schema.sql` 建表、约束、索引；`sql/seed.sql` 仅供开发演示，准备 12–15 张样例工单、四档字典及一致的关联数据。生产单独初始化首位管理员和分级规则。

## 2. 查询与报表

- 列表在 SQL 过滤可见范围与筛选条件后分页。详情 LEFT JOIN 工单、资产及两角色用户，再分页查询评估历史。
- 时间轴用 UNION ALL 合并记录，关联用户取显示名，在 SQL 统一排序分页。
- 统计按需求口径在数据库 GROUP BY；高风险资产仅对有效已解决样本计算恢复秒数；一致率与评估耗时分别聚合，防止一对多放大统计。

实测查询计划、索引、并发及回滚结果归档于 [SQL 验证材料](../sql-evidence/README.md)。
