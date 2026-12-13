# Incident Triage Hub｜事件分级与影响评估助手

面向高校信息中心与企业 IT 运维团队的 Java Web 课设（T12）。支持事件上报、AI 辅助定级、处置、验证、归档与统计；外部模型不可用时使用本地规则。

当前处于设计阶段。技术栈为 Java 21、Spring Boot、MyBatis-Plus、MySQL、Maven，配套 Vue 3 + TypeScript 前端。规划 3 类角色、7 张业务表、1 张管理审计表、32 个接口。

## 文档

| 文档 | 内容 |
| --- | --- |
| [需求](docs/requirements.md) | 功能、权限、状态机和统计规则 |
| [后端设计](docs/backend.md) | 工程、数据库、事务、AI 与配置 |
| [API 契约](docs/api.md) | 32 个接口、字段及错误码 |
| [前端设计](docs/frontend.md) | 页面与交互 |
| [实施计划](docs/plan.md) | 三人职责、开发顺序、交接与交付 |
| [验收清单](docs/acceptance.md) | 30 个用例及 MySQL 实验 |

后端按 A（账号、主数据）→ B（工单）→ C（AI、统计）接力；此外 A 负责部署和报告，B 负责验收和数据库实验，C 负责全部前端。

## 运行

以下是拟定启动方式，工程完成后执行。

1. 安装 Java 21、Maven、MySQL 8.4.13 及工程指定 Node.js/pnpm。建立独立开发库，使用 MySQL 客户端执行 `SOURCE sql/schema.sql;`、`SOURCE sql/seed.sql;`。
2. 配置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`（见[配置约定](docs/backend.md#5-配置与打包)）。首次运行可不配置外部模型，在根目录运行：

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = 'dev'
   mvn clean verify
   java -jar target/incident-triage-hub.jar
   ```

3. 确认 `GET /api/health` 为 UP。后端可通过 Knife4j 或 API 客户端独立验证。在另一终端运行：

   ```powershell
   cd frontend
   pnpm install --frozen-lockfile
   pnpm dev
   ```

4. 打开 Vite 输出的地址（拟定默认 `http://localhost:5173`），登录三类演示账号完成[工单主线](docs/requirements.md#4-工单生命周期)。发布时前端执行 `pnpm build`，后端使用 prod，按[打包约定](docs/backend.md#5-配置与打包)部署。
