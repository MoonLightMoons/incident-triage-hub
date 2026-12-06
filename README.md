# Incident Triage Hub｜事件分级与影响评估助手

面向高校信息中心与企业 IT 运维团队的事件管理系统，支持 AI 辅助定级、工单处置、验证归档与复盘统计。外部模型不可用时使用本地规则。

当前处于设计阶段。后端计划采用 Java 21、Spring Boot、MyBatis-Plus、MySQL 和 Maven；前端计划采用 Vue 3、TypeScript、Vite 和 Element Plus。提供 3 类角色、7 张表、32 个接口及对应的浏览器操作页面。

## 文档

[文档首页](docs/README.md)包含模块划分、接口开发约定与完整目录。

| 文档 | 内容 |
| --- | --- |
| [需求规格](docs/design/requirements.md) | 业务范围、权限、状态机、评估与统计规则 |
| [系统设计](docs/design/architecture.md) | 架构、事务和配置 |
| [前端设计](docs/design/frontend.md) | 页面、角色权限、交互及接口对接 |
| [数据库设计](docs/database/schema.md) | 表、索引和查询 |
| [AI 评估设计](docs/ai/assessment.md) | 双引擎与本地评分 |
| [API 契约](docs/design/api.md) | 接口、参数、响应与错误码 |
| [实施计划](docs/plans/README.md) | 三人接力、开发内容与交接验收 |
| [操作手册](docs/operations/workflow.md) | 启动与工单操作 |
| [验收清单](docs/testing/acceptance.md) | 30 个验收用例与报表样例 |
| [SQL 验证材料](docs/sql-evidence/README.md) | MySQL 实验记录与证据 |

开发顺序为完整后端（A）→ 完整前端（B）→ 系统验收与交付（C）。A 交付数据库及全部 32 个接口，B 基于可运行的后端完成全部页面，C 负责全量测试、缺陷修复、部署及课程设计材料。各阶段验收后交接。
