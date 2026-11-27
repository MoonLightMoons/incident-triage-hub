# T12｜系统设计

业务规则见[需求规格](REQUIREMENTS.md)，对外接口见 [API 契约](API.md)。

## 1. 应用边界和模块

Java 21、Spring Boot 3.3.x、Maven、MySQL 8.0、MyBatis-Plus 3.5.x。使用 JJWT 0.12.x、BCrypt、Jakarta Validation、Knife4j（开发环境）、RestClient（兼容 OpenAI 协议的模型接口）。具体依赖小版本在工程初始化时固定。

```text
src/main/java/com/g01/incident/
├── common        # Result<T>、枚举、分页
├── config        # MVC、MyBatis-Plus、Knife4j、外部配置
├── security      # JWT、拦截器、角色注解、用户上下文
├── exception     # 业务及全局异常处理
├── controller    # DTO 校验与 HTTP 响应
├── service       # 业务、权限、事务、评估
├── mapper        # 持久层
└── model         # Entity、DTO、VO
src/main/resources/mapper/  # XML 查询
sql/                       # schema.sql、seed.sql
```

Controller 调用 Service，Service 负责权限、业务和事务，Mapper 访问数据库。单表条件使用 Wrapper，多表检索及聚合使用 Mapper XML。实体与 DTO/VO 分离。

## 2. 数据模型：7 张表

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

## 3. 认证和审计

- AuthInterceptor 验证 JWT 签名、有效期、当前账号、角色和令牌版本，完成后清理请求上下文。Controller 使用 `@RequireRole` 校验角色，Service 复用工单可见性判定。操作者从上下文取，SQL 使用绑定参数。
- 变更管理员状态/角色前事务内加锁并重算启用管理员，保护最后一名。变更分数边界锁定四档并整组校验。
- 用户、资产、规则变更提交成功后写管理审计日志，含操作者、目标、前后值、时间和请求 ID。工单状态日志在业务事务中入库。错误和模型降级原因关联请求 ID，日志脱敏。

## 4. 状态机和事务

`IncidentStateMachine` 按[需求状态图](REQUIREMENTS.md#4-工单生命周期)校验。以下写入通过 Spring 事务完整回滚。

| 场景 | 写入顺序及并发条件 |
| --- | --- |
| 上报 | 请求入口捕获 UTC 分钟，使用上报人、资产、trim 后标题和分钟生成防重摘要。事务外评估；短事务内锁定资产、校验启用，插入工单、首次评估、初始日志。仅防重键冲突返回 `40902`。 |
| 认领定级 | 根据 ID、待分诊状态、处理人为空和版本条件更新，保存处理人、最终等级、参考评估、建议快照、理由、版本；同事务更新采纳标记及状态日志。 |
| 补充及流转 | 条件更新匹配 ID、前置状态、版本；撤回、驳回需未认领。流转写状态日志，成功更新版本。 |
| 提请验证 | 状态变更、REPAIR 记录（结论及验证字段）、状态日志同事务。验证通过才写解决时间，打回保留原责任人与等级。 |
| 追加处置 | 短事务锁定工单并重查状态、归属，追加记录，版本不变。 |
| 复评 | 读取版本、状态及权限，事务外评估，再锁定工单重查三者。通过后追加评估，过期结果丢弃。 |

条件更新行数为零则回滚，按最新状态/版本判定错误（当前读或失败事务结束后重查）。抢单失利与版本冲突遵循 API 错误约定，避免自动重试。

## 5. 评估服务与报表查询

### 评估

模型调用仅发送需求允许的清理后文本与配置。校验 JSON 必填字段、0–100 整数评分、分数与等级匹配；每次至多一次外部调用。失败走本地规则，记录引擎、模型名及耗时。

本地规则建议基线如下。

| 条件 | 得分 |
| --- | --- |
| 资产重要度 1–5 | 0、10、20、30、40 |
| 偶发超时、响应慢 | +15 |
| 核心接口超时、部分不可用、登录失败 | +35 |
| 全面不可用、全校断网、数据损坏、宕机 | +60 |
| 无信号词 | +0 |

按最高命中档加分，合分限制在 0–100，按当前分级字典映射。线索不足标为待确认，影响范围和根因接受人工核验。C 负责固化关键词和边界样例。

### 查询

- 列表在 SQL 过滤可见范围与筛选条件后分页。详情 LEFT JOIN 工单、资产及两角色用户，再分页查询评估历史。
- 时间轴用 UNION ALL 合并记录，关联用户取显示名，在 SQL 统一排序分页。
- 统计按需求口径在数据库 GROUP BY；高风险资产仅对有效已解决样本计算恢复秒数；一致率与评估耗时分别聚合，防止一对多放大统计。

## 6. 配置、运行和交付约束

| 环境变量 | 说明 |
| --- | --- |
| `DB_URL, DB_USERNAME, DB_PASSWORD` | JDBC URL（UTC）、账号凭据，开发与生产数据库隔离。 |
| `JWT_SECRET, JWT_EXPIRE_HOURS` | 至少 32 字节随机密钥 Base64 编码，建议有效期 8 小时。 |
| `AI_BASE_URL, AI_API_KEY, AI_MODEL` | 配齐且获准后启用外部模型，缺项走本地规则。 |
| `AI_CONNECT_TIMEOUT_MS, AI_READ_TIMEOUT_MS` | 正整数毫秒，建议 2000、5000。 |
| `SPRING_PROFILES_ACTIVE, SERVER_PORT` | dev 开启 Knife4j，prod 关闭调试页及详细 SQL 日志；端口默认 8080。 |

健康检查执行轻量数据库探活。Maven 固定打包 `target/incident-triage-hub.jar`。仓库配置仅使用占位值，密钥外置。

## 7. 课程要求对照

沿用原设计的条款编号，原始评分表待确认。4.1/4.3/4.9 对应工程分层、配置及交付；4.2 对应七表；4.4 对应接口；4.5 对应认证授权；4.6 对应状态、事务与并发；4.7 对应联查、分页、聚合；4.8 对应校验、异常与脱敏。
