# Incident Triage Hub — Agent 协作规范

适用于本仓库及所有子目录。项目是事件分级与影响评估后端（T12），当前处于设计阶段。

## 沟通与工程

- 使用中文沟通、编写文档和提交信息。明确说明未知项，避免猜测。
- 根目录为 Maven 工程，使用 Java 21、Spring Boot 3.3.x、MyBatis-Plus 3.5.x、MySQL 8.0。应用包名 `com.g01.incident`，按 Controller、Service、Mapper、DTO/VO 分层。
- 数据库脚本统一放在 `sql/`，先执行 `schema.sql`，再按需导入开发环境的 `seed.sql`。本期通过 Knife4j 或 API 客户端演示。
- 业务以 [需求规格](docs/design/requirements.md) 为准，接口以 [API 契约](docs/design/api.md) 为准，表结构以[数据库设计](docs/database/schema.md)为准，事务以[系统设计](docs/design/architecture.md)为准。

## 业务与技术约束

- 统一使用 `/api` 前缀、数字业务码和 `{code, message, data, requestId}` 响应。请求入参用 DTO 校验，响应不得暴露密码摘要及无关个人信息。
- 服务端校验 JWT、当前账号状态、角色和令牌版本。工单查询、详情、时间轴及写入须校验角色和数据归属，操作者身份由服务端获取。
- 工单仅允许需求规格中的状态流转。上报、认领定级、提交验证等关联写入与状态日志同事务。修改描述及流转校验版本，防重和并发以数据库约束及条件更新为准。
- AI 建议由人工确认等级。无外部模型配置、调用异常或结果无效时使用本地规则。复评不得改写定级快照，外部调用放在数据库写事务之外。
- 修改业务、表结构或接口时，同步维护对应需求、SQL、API 契约和验收用例。文档目录见[文档首页](docs/README.md)，按[三人接力开发计划](docs/plans/README.md)逐段交接。

## Git

- 禁止在 `main` 上提交或推送。按任务创建 `feat/...`、`fix/...`、`docs/...`、`chore/...` 或 `refactor/...` 分支，经 PR 审查后合并。
- 每次提交只包含一项完整、可独立审查的改动，不混入他人的工作区修改。通过必要检查后，可按用户授权创建本地原子提交。
- 提交信息为 `<类型>: <中文描述>`，如 `docs: 精简项目设计文档`。
- 推送、创建或合并 PR、重置、改写历史和删除远端分支须另行授权。
- 不提交 `target/`、IDE 配置、临时产物、真实密码、API Key 或 Token。运行凭据经环境变量或部署密钥注入。

## 自检

- 后端变更运行 `mvn test`，交付前运行 `mvn clean verify`。测试业务行为时核对 [验收清单](docs/testing/acceptance.md)。
- 文档变更检查链接、接口数量、状态流转及需求与用例的对应关系。尚未具备构建或测试条件时，说明未执行项及原因。
