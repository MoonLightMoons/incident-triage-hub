# 后端设计

Java Web 为项目核心。业务规则见[需求规格](requirements.md)，HTTP 请求与响应见 [API 契约](api.md)。

## 1. 工程与分层

Java 21、Spring Boot 3.3.x、Maven、MyBatis-Plus 3.5.x、MySQL 8.0.46；使用 JJWT 0.12.x、BCrypt、Jakarta Validation、Knife4j（dev）、Spring AI 1.0.3（`spring-ai-starter-model-openai`，`ChatClient` + `OpenAiChatModel` 兼容 OpenAI 协议的模型接口）。A 初始化时固定依赖版本。

根目录为 Maven 工程，包名 `com.g01.incident`。`common` 提供统一响应、枚举及分页；`config/security/exception` 负责配置、认证及异常；`controller/service/mapper/model` 分别处理请求、业务事务、持久化和 Entity/DTO/VO。单表条件使用 Wrapper，联查与聚合 SQL 位于 `src/main/resources/mapper/`。

## 2. 数据库（10 张业务表、1 张审计表）

ID 为正整数自增主键；时间统一 UTC、`DATETIME(6)`；外键不级联删除历史。

| 表 | 字段 | 关键约束 |
| --- | --- | --- |
| `sys_user` | `id, username, password_hash, real_name, role, department, phone, status, token_version, created_at, updated_at` | 用户名唯一；令牌版本初始 0，改密或停用递增；角色/状态索引。 |
| `biz_asset` | `id, asset_code, asset_name, category, criticality, owner_name, sla_response_min, status, created_at, updated_at` | 编码唯一，重要度 1–5，SLA 正整数；类别/状态索引。 |
| `biz_severity_rule` | `id, severity_code, severity_name, score_min, score_max, sla_resolve_hours, ai_prompt_hint, updated_at` | 等级编码唯一；校验 0 ≤ min ≤ max ≤ 100、SLA 正整数。 |
| `biz_local_scoring_rule` | `id, config_json, updated_at` | 固定单行 `id = 1`，JSON 保存资产重要度 1–5 基础分及信号词加分档位；未初始化时回退默认规则。 |
| `biz_llm_config` | `id, enabled, base_url, api_key, model_name, temperature, max_tokens, connect_timeout_ms, read_timeout_ms, system_prompt, updated_at` | 固定单行 `id = 1`，保存管理员在线配置的 LLM 参数；`api_key` 经 AES-256-GCM（`enc:v1:`）加密落库、对外脱敏，未配置时回退环境变量。 |
| `biz_ai_discussion` | `id, incident_id, role, operator_id, content, assessment_id, engine_type, model_name, latency_ms, created_at` | 工单外键、操作者外键、可选关联新评估外键；支撑评估师/管理员与 AI 多轮上下文讨论。 |
| `biz_incident` | `id, incident_no, title, description, asset_id, reporter_id, assignee_id, ai_severity, impact_score, final_severity, reference_assessment_id, triage_reason, status, dedup_key, version, occurred_at, created_at, resolved_at, updated_at` | 工单号、防重键分别唯一；资产、两责任人外键。建单时处理人、最终等级、参考评估及解决时间为空。定级验证评估属于本单。 |
| `biz_ai_assessment` | `id, incident_id, engine_type, model_name, suggested_severity, impact_score, affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at` | 工单外键；时间、ID 升序首条为首次评估。 |
| `biz_incident_action` | `id, incident_id, operator_id, action_type, action_detail, cost_minutes, verify_method, expected_result, created_at` | 工单、操作者外键；普通记录验证字段可空。 |
| `biz_incident_status_log` | `id, incident_id, from_status, to_status, operator_id, remark, created_at` | 工单、操作者外键；首条原状态 NULL。 |
| `sys_admin_audit_log` | `id, operator_id, target_type, target_id, action, before_json, after_json, request_id, created_at` | 操作者外键；目标类型为 USER、ASSET、SEVERITY_RULE、LOCAL_RULE、LLM_CONFIG，操作为 CREATE 或 UPDATE，前后值采用 JSON（LLM 配置仅记脱敏视图，不落明文密钥）。仅追加，不得通过业务接口修改或删除。`(target_type, target_id, created_at, id)`、`request_id` 索引。 |

索引：三张明细表用 `(incident_id, created_at, id)`；工单的 `reporter_id`、`assignee_id`、`status` 分别与 `(created_at,id)` 组成索引；报表用 `(asset_id, created_at)`、`(created_at, final_severity, status)`。工单号随机段冲突可有限重试，勿混淆防重键冲突。

`sql/schema.sql` 建表、约束及索引；`sql/seed.sql` 仅为开发演示，准备三类账号、启停资产、四档字典及 12–15 张关联一致的样例工单。生产单独初始化首位管理员及分级规则。

### 查询

- 列表在 SQL 先过滤归属及筛选条件，再分页。详情 LEFT JOIN 工单、资产和两责任人，再分页查评估历史。
- 时间轴 UNION ALL 合并状态及处置记录，关联操作者显示名，统一排序分页。
- 报表按[统计口径](requirements.md#6-复盘与报表) GROUP BY；高风险资产仅对有效已解决样本计算恢复耗时；一致率与评估耗时独立聚合，防止一对多放大统计。

## 3. 认证、事务和审计

- `AuthInterceptor` 校验 JWT 签名、有效期、当前账号、角色及令牌版本，结束后清理上下文。Controller 用 `@RequireRole` 判断角色，Service 校验工单归属。操作者来自服务端上下文，SQL 使用参数绑定。
- 管理员状态/角色变更在事务内加锁保护最后一名启用管理员；分级边界变更锁定四档并整组校验。
- 管理员改变用户角色或启停状态、新增或修改资产、修改分级规则或本地评分规则时，在同一数据库事务内写业务数据和 `sys_admin_audit_log`，再一并提交；更新前锁定并读取目标旧值。只记录实际变更的允许字段；新增资产的 `before_json` 为 NULL，四档规则批量修改按变更档位分别记录，共用请求 ID。审计写入失败则业务整体回滚，返回 `50000`；失败的操作不留下成功审计记录。审计字段不得包含密码、密码摘要、Token、密钥等敏感信息，且不随普通业务响应返回。
- 工单状态日志与业务同事务。普通错误及模型降级日志脱敏并关联请求 ID。

`IncidentStateMachine` 按[状态机](requirements.md#4-工单生命周期)判断合法流转。关联写入通过 Spring 事务整体回滚：

| 场景 | 写入与并发条件 |
| --- | --- |
| 上报 | 请求入口捕获 UTC 自然分钟，以人、资产、trim 后标题及分钟生成防重键。事务外评估，短事务内锁定资产并检查启用状态，插入工单、首次评估和初始日志；仅防重键冲突返回 `40902`。 |
| 认领定级 | 条件更新匹配 ID、待分诊、处理人为空及版本，保存处理人、最终等级、参考评估和定级快照、理由、版本；同事务更新采纳标记及日志。 |
| 补充及流转 | 条件更新匹配 ID、前置状态及版本，撤回/驳回须未认领；流转写日志，成功后版本加 1。 |
| 提请验证 | 状态变更、REPAIR 记录及状态日志同事务；验证通过写解决时间，打回保留责任人与等级。 |
| 追加处置 | 短事务锁工单并重查状态和归属，追加记录，版本不变。 |
| 复评 | 读取版本、状态及权限，在事务外评估；锁定工单重查三者，通过后追加评估，否则丢弃。 |

条件更新 0 行则回滚，以当前读或事务结束后重查判断最新状态/版本并返回契约错误，避免自动重试。

## 4. AI 评估

预览、上报和复评共用评估入口。同一上报人在预览后 10 分钟内未改动资产、标题与描述即正式提交时，服务端单次复用刚刚缓存的预览结果（防前端篡改，且避免重复调用模型导致分数波动）；内容变更或过期则重新评估。复评先在事务外计算，再锁定账号和工单，重新核对角色、令牌版本、归属、状态和版本后写入评估。外部调用基于 Spring AI `ChatClient` 对接 OpenAI 兼容模型（支持 HTTP/HTTPS 与自动重连，不限制响应体大小或强制严格 JSON 校验），仅发送清理后文本及分级配置；调用失败或超时时自动降级本地规则。记录引擎、模型名及耗时。

| 本地评分条件 | 得分 |
| --- | --- |
| 资产重要度 1–5 | 0、10、20、30、40 |
| 偶发超时、响应慢 | +15 |
| 核心接口超时、部分不可用、登录失败 | +35 |
| 全面不可用、全校断网、数据损坏、宕机 | +60 |
| 无信号词 | +0 |

仅取最高命中档加分，总分限制 0–100，按当前字典映射等级。以上为默认基线，管理员可通过 `PUT /api/local-rules` 在线调整资产重要度 1–5 基础分及信号词加分档位（仅影响后续新评估，不改写历史快照）。线索不足标为待确认，结果由人工核验。模型调用在数据库写事务之外，不能改写已定级快照。

## 5. 配置与打包

| 环境变量 | 约定 |
| --- | --- |
| `DB_URL, DB_USERNAME, DB_PASSWORD` | JDBC UTC，开发/生产独立数据库与账号。 |
| `JWT_SECRET, JWT_EXPIRE_HOURS` | 至少 32 字节随机密钥 Base64 编码，有效期建议 8 小时。 |
| `AI_BASE_URL, AI_API_KEY, AI_MODEL` | 配齐且获准后启用，缺项走本地规则。 |
| `AI_CONNECT_TIMEOUT_MS, AI_READ_TIMEOUT_MS` | 正整数毫秒，建议 2000、5000。 |
| `SPRING_PROFILES_ACTIVE, SERVER_PORT` | dev 启用 Knife4j，prod 关闭调试页和详细 SQL 日志；dev 默认 9001，prod 默认 8080。 |

健康检查执行轻量数据库探活，Maven 打包 `target/incident-triage-hub.jar`，配置只提交占位值。Vite 开发代理 `/api` 至后端；生产静态托管 `frontend/dist/`，`/api` 转发后端，页面路由回退至 `index.html`。密钥仅在后端配置。
