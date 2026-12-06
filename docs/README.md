# 模块与接口开发约定

Incident Triage Hub（T12）采用 Java 21、Spring Boot、MyBatis-Plus 和 MySQL，前端采用 Vue 3 和 TypeScript。当前处于设计阶段，前后端应用及 SQL 脚本待实现。

## 1. 三人接力分工

| 负责部分 | 计划分工 | 后端与数据 | 前端页面 |
| --- | --- | --- | --- |
| 工程底座与账号主数据 | A | 初始化全部 7 张表，完成用户、资产及字典业务 | 公共布局、登录注册、个人中心、用户/资产/分级规则 |
| 完整工单业务 | B | 工单、状态日志、处置及首次评估 | 工单工作台、上报、详情、时间轴及各状态操作 |
| AI 评估、统计与交付 | C | 复用评估及工单数据，接入模型并统计 | 预评估、复评、统计报表及完整页面联调 |

后端采用 `com.g01.incident` 分层结构。Controller 负责请求校验与响应，Service 负责业务、权限与事务，Mapper/XML 负责数据库访问。实体、DTO 和 VO 分开维护。

前端统一在 `frontend/` 开发，复用 A 建立的布局、路由、会话及请求封装，页面划分与接口映射见[前端设计](design/frontend.md)。

## 2. 接口约定

接口统一使用 `/api` 前缀、`Result<T>` 响应。成功 HTTP 状态和业务码均为 200。除健康、注册和登录外使用 JWT，并按当前角色及工单归属鉴权。完整参数、分页、错误码及 32 个规划接口见 [API 契约](design/api.md)。

## 3. 文档目录

```text
docs/
├── README.md                   # 模块及开发约定
├── design/
│   ├── requirements.md         # 业务需求与验收规则
│   ├── architecture.md         # 架构、事务与配置
│   ├── frontend.md             # 页面与交互设计
│   └── api.md                  # HTTP 接口契约
├── database/
│   └── schema.md                # 表、索引及查询设计
├── ai/
│   └── assessment.md            # AI 双引擎及规则评分
├── plans/
│   ├── README.md                # 三人接力、交接规则
│   ├── 01-foundation-and-design.md
│   ├── 02-incident-workflow.md
│   └── 03-ai-and-delivery.md
├── operations/
│   └── workflow.md              # 启动与操作流程
├── testing/
│   └── acceptance.md            # 30 个验收用例
└── sql-evidence/
    └── README.md                # 数据库实验记录约定
```

表结构和查询以[数据库设计](database/schema.md)为准，SQL 脚本位于仓库根目录 `sql/`。验收按[验收清单](testing/acceptance.md)执行，MySQL 实测记录归档至 [sql-evidence/](sql-evidence/README.md)。

## 4. 接力开发

按 A → B → C 的顺序开发，验收通过后移交下一位。每人负责的接口、测试和交接条件见[三人接力开发计划](plans/README.md)。启动与联调见[操作手册](operations/workflow.md)。
