# T12｜系统设计

业务规则见[需求规格](requirements.md)，对外接口见 [API 契约](api.md)。

## 1. 应用边界和模块

Java 21、Spring Boot 3.3.x、Maven、MySQL 8.0、MyBatis-Plus 3.5.x。使用 JJWT 0.12.x、BCrypt、Jakarta Validation、Knife4j（开发环境）、RestClient（兼容 OpenAI 协议的模型接口）。具体依赖小版本在工程初始化时固定。

浏览器前端采用 Vue 3、TypeScript、Vite、Element Plus、Vue Router、Pinia 与 Axios。根目录保留 Maven 工程，`frontend/` 是独立的 pnpm 工程，通过 `/api` 调用 Spring Boot，页面直接复用现有接口。详见[前端设计](frontend.md)。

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
frontend/                  # Vue 前端工程
```

Controller 调用 Service，Service 负责权限、业务和事务，Mapper 访问数据库。单表条件使用 Wrapper，多表检索及聚合使用 Mapper XML。实体与 DTO/VO 分离。

## 2. 数据与评估

数据模型、索引和查询设计见[数据库设计](../database/schema.md)。本地规则、模型适配及评分见[AI 评估设计](../ai/assessment.md)。

## 3. 认证和审计

- AuthInterceptor 验证 JWT 签名、有效期、当前账号、角色和令牌版本，完成后清理请求上下文。Controller 使用 `@RequireRole` 校验角色，Service 复用工单可见性判定。操作者从上下文取，SQL 使用绑定参数。
- 变更管理员状态/角色前事务内加锁并重算启用管理员，保护最后一名。变更分数边界锁定四档并整组校验。
- 用户、资产、规则变更提交成功后写管理审计日志，含操作者、目标、前后值、时间和请求 ID。工单状态日志在业务事务中入库。错误和模型降级原因关联请求 ID，日志脱敏。

## 4. 状态机和事务

`IncidentStateMachine` 按[需求状态图](requirements.md#4-工单生命周期)校验。以下写入通过 Spring 事务完整回滚。

| 场景 | 写入顺序及并发条件 |
| --- | --- |
| 上报 | 请求入口捕获 UTC 分钟，使用上报人、资产、trim 后标题和分钟生成防重摘要。事务外评估；短事务内锁定资产、校验启用，插入工单、首次评估、初始日志。仅防重键冲突返回 `40902`。 |
| 认领定级 | 根据 ID、待分诊状态、处理人为空和版本条件更新，保存处理人、最终等级、参考评估、建议快照、理由、版本；同事务更新采纳标记及状态日志。 |
| 补充及流转 | 条件更新匹配 ID、前置状态、版本；撤回、驳回需未认领。流转写状态日志，成功更新版本。 |
| 提请验证 | 状态变更、REPAIR 记录（结论及验证字段）、状态日志同事务。验证通过才写解决时间，打回保留原责任人与等级。 |
| 追加处置 | 短事务锁定工单并重查状态、归属，追加记录，版本不变。 |
| 复评 | 读取版本、状态及权限，事务外评估，再锁定工单重查三者。通过后追加评估，过期结果丢弃。 |

条件更新行数为零则回滚，按最新状态/版本判定错误（当前读或失败事务结束后重查）。抢单失利与版本冲突遵循 API 错误约定，避免自动重试。

## 5. 查询与报表

列表、详情、时间轴及统计的查询实现见[数据库查询设计](../database/schema.md#2-查询与报表)。

## 6. 配置、运行和交付约束

| 环境变量 | 说明 |
| --- | --- |
| `DB_URL, DB_USERNAME, DB_PASSWORD` | JDBC URL（UTC）、账号凭据，开发与生产数据库隔离。 |
| `JWT_SECRET, JWT_EXPIRE_HOURS` | 至少 32 字节随机密钥 Base64 编码，建议有效期 8 小时。 |
| `AI_BASE_URL, AI_API_KEY, AI_MODEL` | 配齐且获准后启用外部模型，缺项走本地规则。 |
| `AI_CONNECT_TIMEOUT_MS, AI_READ_TIMEOUT_MS` | 正整数毫秒，建议 2000、5000。 |
| `SPRING_PROFILES_ACTIVE, SERVER_PORT` | dev 开启 Knife4j，prod 关闭调试页及详细 SQL 日志；端口默认 8080。 |

健康检查执行轻量数据库探活。Maven 固定打包 `target/incident-triage-hub.jar`。仓库配置仅使用占位值，密钥外置。

开发时 Vite 代理 `/api` 至 Spring Boot（默认 `http://localhost:8080`）。前端执行 `pnpm build`，通过类型检查并生成 `frontend/dist/`；交付环境由静态服务托管该目录，将 `/api` 转发至后端，页面路由回退至 `index.html`。数据库、JWT 签名密钥及模型配置仅置于后端。

## 7. 课程要求对照

沿用原设计的条款编号，原始评分表待确认。4.1/4.3/4.9 对应工程分层、配置及交付；4.2 对应七表；4.4 对应接口；4.5 对应认证授权；4.6 对应状态、事务与并发；4.7 对应联查、分页、聚合；4.8 对应校验、异常与脱敏。
