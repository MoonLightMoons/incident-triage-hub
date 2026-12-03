# 模块与接口开发约定

Incident Triage Hub（T12）采用 Java 21、Spring Boot、MyBatis-Plus 和 MySQL。当前处于设计阶段，应用及 SQL 脚本待实现。

## 1. 业务模块与分工

| 模块 | 计划分工 | 数据表 | 设计依据 |
| --- | --- | --- | --- |
| 公共架构、账号与主数据 | A | `sys_user`、`biz_asset`、`biz_severity_rule` | [架构](design/architecture.md)、[账号与主数据](design/requirements.md#3-账号和主数据) |
| 工单与状态流转 | B | `biz_incident`、`biz_incident_status_log` | [生命周期](design/requirements.md#4-工单生命周期)、[事务](design/architecture.md#4-状态机和事务) |
| AI 评估、处置及统计 | C | `biz_ai_assessment`、`biz_incident_action` | [AI 评估](ai/assessment.md)、[处置与报表](design/requirements.md#5-ai-评估处置记录和时间轴) |

后端采用 `com.g01.incident` 分层结构。Controller 负责请求校验与响应，Service 负责业务、权限与事务，Mapper/XML 负责数据库访问。实体、DTO 和 VO 分开维护。

## 2. 接口约定

接口统一使用 `/api` 前缀、`Result<T>` 响应。成功 HTTP 状态和业务码均为 200。除健康、注册和登录外使用 JWT，并按当前角色及工单归属鉴权。完整参数、分页、错误码及 32 个规划接口见 [API 契约](design/api.md)。

## 3. 文档目录

```text
docs/
├── README.md                   # 模块及开发约定
├── design/
│   ├── requirements.md         # 业务需求与验收规则
│   ├── architecture.md         # 架构、事务与配置
│   └── api.md                  # HTTP 接口契约
├── database/
│   └── schema.md                # 表、索引及查询设计
├── ai/
│   └── assessment.md            # AI 双引擎及规则评分
├── plans/
│   ├── README.md                # 认领流程、阶段总览
│   ├── 01-foundation-and-design.md
│   ├── 02-incident-workflow.md
│   ├── 03-ai-and-hardening.md
│   └── 04-delivery.md
├── operations/
│   └── workflow.md              # 启动与操作流程
├── testing/
│   └── acceptance.md            # 30 个验收用例
└── sql-evidence/
    └── README.md                # 数据库实验记录约定
```

表结构和查询以[数据库设计](database/schema.md)为准，SQL 脚本位于仓库根目录 `sql/`。验收按[验收清单](testing/acceptance.md)执行，MySQL 实测记录归档至 [sql-evidence/](sql-evidence/README.md)。

## 4. 阶段任务

从[阶段任务计划与认领流程](plans/README.md)进入当前阶段，按任务编号认领、开发和验收。启动与联调步骤见[操作手册](operations/workflow.md)。
