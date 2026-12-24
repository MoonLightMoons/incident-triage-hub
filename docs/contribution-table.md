# 贡献表（contribution-table）

- 项目：事件分级与影响评估助手（T12）· 第 1 组
- 仓库：https://github.com/MoonLightMoons/incident-triage-hub
- 统计口径：`main @ 6dcccc3`；提交数取自 `git shortlog -sn HEAD`（含合并提交），非合并提交数由 `git shortlog -sn --no-merges HEAD` 得出
- 接口编号对应 `docs/api.md` 的 01–39 号接口；分工与《事件分级与影响评估助手 课程设计报告》表 1-1 一致
- 填写日期：2026-12-24（若打 tag 前有新提交，请用下表命令重算并更新提交数）

## 1. 成员分工与提交

| 成员  | 负责模块                                         | 代表类 / 文件                                                                                                                                                                                                                                                                                                                                                                                                                                                         | 负责接口              | 辅助工作                    | Git 提交数                                              |
| --- | -------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------- | ----------------------- | ---------------------------------------------------- |
| 何国境 | 工程脚手架、数据库脚本、统一响应与异常、账号认证与主数据                 | `pom.xml`、`sql/schema.sql`、`sql/seed.sql`、`common/Result`、`common/PageResponse`、`common/ErrorCode`、`exception/GlobalExceptionHandler`、`security/AuthInterceptor`、`security/JwtTokenProvider`、`security/RequireRole`、`service/AccountService`、`service/CatalogService`、`controller/AuthController`、`controller/UserController`、`controller/AssetController`、`controller/SeverityRuleController`、`controller/HealthController`、`scripts/qa-a.mjs`                                                                                                   | 01–14（14 个）       | 部署说明、启动配置、课程设计报告与答辩材料汇总 | 13（非合并 11）                                           |
| 袁凯  | 工单生命周期、处置记录、时间轴、本地规则评估                       | `controller/IncidentController`、`service/IncidentStateMachine`、`service/IncidentCommandService`、`service/IncidentQueryService`、`service/IncidentRegistrationTx`、`service/ActionService`、`service/TimelineService`、`service/DedupKeyFactory`、`service/IncidentAccessGuard`、`mapper/IncidentMapper`、`mapper/CollaborationMapper`、`mapper/TimelineMapper`、`mapper/IncidentStatusLogMapper`、`dto/*`、`docs/sql-evidence/*`、`scripts/qa-b/*`、`docs/qa-report.md` | 15–25、28–29（13 个） | 全量验收、MySQL 约束与并发实验、测试报告 | 20（非合并 20）                                           |
| 胡家源 | 外部 AI 接入、预评估、复评、多轮研判、本地规则与模型配置、统计报表（另负责全部前端） | `controller/AssessmentController`、`controller/StatsController`、`service/StatsService`、`service/assessment/*`、`service/rule/*`、`service/LlmConfigService`、`service/LocalRuleService`、`mapper/StatsMapper`、`mapper/DiscussionMapper`、`mapper/LlmConfigMapper`、`mapper/LocalRuleMapper`、`frontend/**`                                                                                                                                                         | 26–27、30–39（12 个） | 项目经理；全部前端页面实现与前后端联调     | 32（`hjy` 25 + `MoonLightMoons` 7，同一 Git 账号 57747763） |

提交合计 65（非合并 57）；接口合计 14 + 13 + 12 = 39。

## 2. 复算命令（供核对或更新）

```powershell
cd <仓库目录>
git shortlog -sn HEAD            # 含合并提交：hjy 25、袁凯 20、hgjng 13、MoonLightMoons 7
git shortlog -sn --no-merges HEAD   # 不含合并：hjy 25、袁凯 20、hgjng 11、MoonLightMoons 1
git log --author="hgjng" --oneline | Measure-Object -Line          # 何国境
git log --author="袁凯" --oneline | Measure-Object -Line            # 袁凯
git log --author="hjy\|MoonLightMoons" --oneline | Measure-Object -Line  # 胡家源
```

说明：`hjy` 与 `MoonLightMoons` 使用同一邮箱 `57747763+MoonLightMoons@users.noreply.github.com`，属同一位成员（胡家源）；仓库初始提交以 `MoonLightMoons` 显示名推送，后续以 `hjy` 提交。

## 3. 每位成员均可讲清的内容（答辩追问自查）

| 成员  | 需能指出的类 / 表 / 接口                                                                                                                                                           |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 何国境 | `AuthInterceptor` 白名单与角色校验、`GlobalExceptionHandler` 对业务/系统异常的区分、`sys_user` / `biz_asset` / `biz_severity_rule`、`/api/auth/login`（BCrypt + JWT 签发）、`/api/health`           |
| 袁凯  | `IncidentStateMachine` 的 8 状态合法流转与非法流转拒绝、`IncidentCommandService` 的条件更新（`WHERE id=? AND status=? AND version=?`，乐观锁）、`biz_incident.dedup_key` 唯一索引防重、状态日志与业务同事务写入、时间轴多表查询 |
| 胡家源 | `ExternalModel` 超时/非 JSON 时降级到 `RuleBasedAssessmentService`、`biz_llm_config.api_key` 的 AES-256-GCM 加密、`StatsMapper` 三条聚合统计的统计口径、`frontend/src/api.ts` 统一鉴权与角色路由           |

（本表与 `docs/ai-usage-statement.md` 同属提交物，已随代码仓库 tag 一并冻结。）
