# T12｜API 契约

已实现 39 个接口。业务规则见[需求规格](requirements.md)。

## 1. 公共约定

- UTF-8 JSON，含请求体时发送 `Content-Type: application/json`。除免登录接口外使用 `Authorization: Bearer <token>`。
- `R` = REPORTER，`A` = ANALYST，`M` = ADMIN。“登录”指任一启用账号。工单接口同时校验归属。
- 成功 HTTP 与业务码均为 200。错误见第 7 节。无业务数据时 `data: null`。
- `{id}` 为正整数 ID。补充描述和流转必须传最新非负整数 `version`，初始为 0，成功更新后加 1。列表、详情、写入返回新版本。
- 时间为带时区 ISO 8601，响应统一 UTC。筛选使用 `createdFrom`（含）、`createdTo`（不含），同时提供或省略，且起点早于终点。
- `page` 默认 1，`size` 默认 20、范围 1–100。返回 `{items, page, size, total}`，空页为 `items: []`，总数仍为过滤后的计数。
- 文本先 trim 再校验（密码除外），拒绝未声明的 JSON 字段。操作者、角色、目标流转状态、评估结果和审计时间由服务端确定。

```json
{
  "code": 200,
  "message": "成功",
  "data": {"id": 42, "incidentNo": "INC20261120-8K4NR", "status": "PENDING_TRIAGE", "version": 0},
  "requestId": "req-example-42"
}
```

### 字段约束

| 字段 | 约束（字符数为建议初值） |
| --- | --- |
| `username` | 统一 trim、转小写后匹配 `[a-z0-9_]{3,32}`。 |
| `password`、`oldPassword`、`newPassword` | 8–64 字符且 UTF-8 不超过 72 字节，不 trim。 |
| `realName`、`department`、`phone` | 实名 1–64，部门、电话可选，最长 100、32。 |
| `assetCode`、`assetName`、`category`、`ownerName` | 编码 1–32、名称 1–100、类别 1–64，负责人可选且最长 64。 |
| `criticality`、`status`、SLA | 重要度 1–5 整数，账号/资产状态为 1（启用）或 0（停用），`slaResponseMin`、`slaResolveHours` 为正整数。 |
| `severityName`、`aiPromptHint`、`scoreMin`、`scoreMax` | 名称 1–32，提示最多 500，分数为 0–100 整数。 |
| `title`、`description` | 1–120、1–4000。 |
| `remark`、`reason`、`triageReason` | 最长 500，必填时至少 1 字符。 |
| `repairSummary`、`verifyMethod`、`expectedResult`、`actionDetail` | 必填，上限依次 2000、1000、1000、2000。`costMinutes` 可选、非负整数。 |

## 2. 健康和账号（5 个）

| # | 方法与路径 | 权限 | 入参与返回 |
| --- | --- | --- | --- |
| 01 | `GET /api/health` | 免登录 | 数据库可用为 HTTP 200、`{status:"UP"}`，不可用为 503、`{status:"DOWN"}`。 |
| 02 | `POST /api/auth/register` | 免登录 | `username, password, realName`，可选 `department, phone`；返回账号摘要，角色固定 R。重名 `40904`。 |
| 03 | `POST /api/auth/login` | 免登录 | `username, password` → `{accessToken, tokenType:"Bearer", expiresInSeconds}`。认证失败 `40101`。 |
| 04 | `GET /api/auth/profile` | 登录 | 本人 `{id, username, realName, role, department, phone, status}`。 |
| 05 | `PUT /api/auth/password` | 登录 | `oldPassword, newPassword`；旧密码错误 `40001`，成功返回 null 并使旧令牌失效。 |

## 3. 用户与主数据（14 个）

| # | 方法与路径 | 权限 | 入参与返回 |
| --- | --- | --- | --- |
| 06 | `GET /api/users` | M | `username`（模糊）、`role`、`status` 分页；账号管理视图，ID 降序。 |
| 07 | `PUT /api/users/{id}/role` | M | `role` → 更新后账号摘要。最后管理员保护 `40905`。 |
| 08 | `PUT /api/users/{id}/status` | M | `status` → 更新后账号摘要。最后管理员保护 `40905`。 |
| 09 | `GET /api/assets` | 登录 | `keyword`（编码或名称）、`category` 分页，ID 降序。M 可传 `status`，其他仅启用资产。 |
| 10 | `GET /api/assets/{id}` | 登录 | `{id, assetCode, assetName, category, criticality, ownerName, slaResponseMin, status}`。非 M 查询停用资产 `40401`。 |
| 11 | `POST /api/assets` | M | `assetCode, assetName, category, criticality, slaResponseMin`，可选 `ownerName, status`（默认 1）→ 新资产。重复编码 `40904`。 |
| 12 | `PUT /api/assets/{id}` | M | `assetName, category, criticality, slaResponseMin, ownerName, status` 至少一项，编码固定；返回资产。 |
| 13 | `GET /api/severity-rules` | 登录 | P0 至 P3，项为 `{id, severityCode, severityName, scoreMin, scoreMax, slaResolveHours, aiPromptHint}`。 |
| 14 | `PUT /api/severity-rules/{id}` | M | 当前档的 `severityName, slaResolveHours, aiPromptHint` 至少一项，或四档 `scoreBands`，也可同时提交；返回四档。 |
| 33 | `GET /api/local-rules` | 登录 | 本地评分规则 `{assetScores:[{criticality,score}], signalTiers:[{bonus,keywords,affectedScope,rootCauseGuess,mitigationSteps}]}`。 |
| 34 | `PUT /api/local-rules` | M | 整组更新资产重要度 1–5 基础分（0–100）及信号词加分档位（最多 20 档、加分 1–100、跨档关键词全局去重），按加分降序保存并返回；与管理审计同事务。 |
| 35 | `GET /api/llm-config` | 登录 | 外部 LLM 动态配置脱敏视图 `{enabled, baseUrl, apiKeyConfigured, apiKeyMasked, modelName, temperature, maxTokens, connectTimeoutMs, readTimeoutMs, systemPrompt, source}`，不回显明文密钥。 |
| 36 | `PUT /api/llm-config` | M | 更新外部 LLM 动态配置并热生效（`apiKey` 留空保留原密钥，`clearApiKey: true` 清除密钥）；脱敏记录写入管理审计，同事务提交。 |
| 39 | `POST /api/llm-config/test` | M | 按当前表单或已存配置探测外部模型连通性（不落库、不暴露密钥），返回 `{ok, modelName, latencyMs, message}`。 |

调整分数时，`scoreBands` 数组中 P0–P3 各出现一次，每项为 `{severityCode, scoreMin, scoreMax}`。整组校验及保存，禁止单独修改某档上下边界。

07、08、11、12、14、34、36 的实际管理变更与审计记录同事务提交。审计写入失败时返回 `50000`，不得保留部分变更；审计记录不包含在业务响应中，本期不增加审计查询接口。

## 4. 事件列表、详情与状态流转（11 个）

| # | 方法与路径 | 权限及前置状态 | 入参及结果 |
| --- | --- | --- | --- |
| 15 | `POST /api/incidents` | R | `title, description, assetId, occurredAt` → 工单摘要及首次 `assessment`。停用资产或未来时间 `40001`，重复 `40902`。 |
| 16 | `GET /api/incidents` | 登录、按归属 | `incidentNo`（精确）、`title`（模糊）、`status, finalSeverity, assetId`、创建时间窗分页，创建时间和 ID 降序。 |
| 17 | `GET /api/incidents/{id}` | 登录、按归属 | 工单详情及 `assessments`（`assessmentPage, assessmentSize`，同分页限制，创建时间和 ID 降序）。 |
| 18 | `PUT /api/incidents/{id}` | R 本人，`PENDING_TRIAGE` | `version, description` → 工单摘要。 |
| 19 | `POST /api/incidents/{id}/triage` | A，未认领 `PENDING_TRIAGE` | `version, finalSeverity`，可选 `assessmentId, triageReason`（人工改级必填）。引用他单评估或缺理由 `40001`。返回摘要及快照，进入 `TRIAGED`。 |
| 20 | `POST /api/incidents/{id}/start` | A 本人负责，`TRIAGED` | `version`、可选 `remark` → `IN_PROGRESS`。 |
| 21 | `POST /api/incidents/{id}/submit-verify` | A 本人负责，`IN_PROGRESS` | `version, repairSummary, verifyMethod, expectedResult`、可选 `costMinutes` → `PENDING_VERIFY`。 |
| 22 | `POST /api/incidents/{id}/verify` | R 原上报人，`PENDING_VERIFY` | `version, passed`（布尔）、`reason`（未通过必填）→ `RESOLVED` 或 `IN_PROGRESS`。 |
| 23 | `POST /api/incidents/{id}/reject` | A，未认领 `PENDING_TRIAGE` | `version, reason` → `REJECTED`。 |
| 24 | `POST /api/incidents/{id}/cancel` | R 本人，未认领 `PENDING_TRIAGE` | `version, reason` → `CANCELLED`。 |
| 25 | `POST /api/incidents/{id}/close` | M，`RESOLVED` | `version`、可选 `remark` → `CLOSED`。 |

- 工单摘要含 `id, incidentNo, title, status, assetId, reporterId, assigneeId, aiSeverity, impactScore, finalSeverity, occurredAt, createdAt, resolvedAt, version`。处理人、最终等级及解决时间可空。流转默认返回摘要。
- 详情增加 `description`、资产摘要（编码、名称、类别、重要度、响应 SLA）、两名责任人的 `{id, realName}`、分页评估、可空的 `referenceAssessmentId, triageReason`。不返回协作者手机号。
- 先校验角色、可见性和状态，再校验版本。已通过前置校验的并发抢单失败返回 `40903`，其他条件更新失败按最新状态/版本返回 `40901` 或 `40903`。

## 5. AI、处置和时间轴（6 个）

| # | 方法与路径 | 权限及状态 | 入参与返回 |
| --- | --- | --- | --- |
| 26 | `POST /api/ai/preview-assess` | R | `assetId, title, description` → 无落库字段的评估。 |
| 27 | `POST /api/incidents/{id}/ai-assess` | A 按归属或 M，限[可复评状态](requirements.md#5-ai-评估处置记录和时间轴) | 无正文，返回新增评估。模型调用期间版本、状态或权限变化时重新校验，过期结果不落库。 |
| 37 | `GET /api/incidents/{id}/ai-discussions` | A 按归属或 M | 按时间升序返回工单 AI 多轮研判讨论历史。 |
| 38 | `POST /api/incidents/{id}/ai-discussions` | A 按归属或 M，限可复评状态 | `message`（必填，≤2000 字）、可选 `generateAssessment`（默认 true）→ 结合工单上下文、资产、评估与处置进展返回纯净 Markdown 回复及 `{userMessage, assistantMessage, assessment}`。另提供流式接口 `POST /api/incidents/{id}/ai-discussions/stream`（`text/event-stream`，推送 `delta` / `done` / `error` 事件）。 |
| 28 | `POST /api/incidents/{id}/actions` | A 本人负责，`IN_PROGRESS` | `actionType`（DIAGNOSE、MITIGATE、REPAIR、NOTIFY）、`actionDetail`、可选 `costMinutes` → 新记录。 |
| 29 | `GET /api/incidents/{id}/timeline` | 登录、按归属 | 分页返回 STATUS、ACTION，时间升序，同时间 ACTION 优先、同类型 ID 升序。 |

评估字段为 `engineType, modelName, suggestedSeverity, impactScore, affectedScope, rootCauseGuess, mitigationSteps, latencyMs`。模型名可空，三项描述文本上限依次 1000、1000、2000。落库后另有 `id, createdAt, isAdopted`。

时间轴通用字段为 `id, entryType, operatorId, operatorName, createdAt`，状态项增加 `fromStatus, toStatus, remark`（首条原状态 null），处置项增加 `actionType, actionDetail, costMinutes`（耗时可空），修复记录还含 `verifyMethod, expectedResult`。用 `entryType + id` 唯一区分条目。

## 6. 统计（3 个）

仅 M，支持公共创建时间窗。口径见[统计需求](requirements.md#6-复盘与报表)。

| # | 方法与路径 | 返回 |
| --- | --- | --- |
| 30 | `GET /api/stats/severity-summary` | 数组 `{finalSeverity, status, count, avgImpactScore}`，P0 至 P3、同等级状态码升序，均分两位小数。 |
| 31 | `GET /api/stats/high-risk-assets` | 前 5 项 `{assetId, assetName, incidentCount, resolvedSampleCount, avgRecoverySeconds}`，秒保留两位。 |
| 32 | `GET /api/stats/ai-adoption-rate` | `{triagedCount, matchedCount, consistencyRate, assessmentCount, avgLatencyMs}`，比率四位、毫秒两位。 |

小数统一 HALF_UP。无样本均值、比例为 null。

## 7. 错误响应与客户端恢复

| HTTP | 业务码 | 原因 |
| --- | --- | --- |
| 400 | `40001` | 参数/分级区间不合法、必填理由缺失 |
| 401 | `40101` | 认证失败或令牌失效 |
| 403 | `40301` | 角色不符 |
| 403 | `40302` | 无工单归属 |
| 404 | `40401` | 资源不存在或停用资产不可见 |
| 409 | `40901` | 非法状态 |
| 409 | `40902` | 重复上报 |
| 409 | `40903` | 版本冲突或并发抢单失败 |
| 409 | `40904` | 用户名或资产编码重复 |
| 409 | `40905` | 停用/降级最后启用管理员 |
| 500 | `50000` | 未预期服务端错误 |
| 503 | `50301` | 健康检查数据库不可用 |

认证 → 角色 → 资源存在性与归属 → 状态与版本。参数错误可在 `data.fieldErrors` 附 `{field, message}` 数组，错误响应不得回显凭据或底层堆栈。客户端恢复见[前端交互约定](frontend.md#3-交互约定)。
