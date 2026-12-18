-- =====================================================================
-- T12 事件分级与影响评估助手 —— 开发/演示种子数据
--
-- 警告：仅限隔离的开发与联调环境使用；生产环境严禁执行本脚本。
--       生产部署只执行 schema.sql，再通过引导流程创建首个管理员。
--
-- 统一演示口令（全部 10 个账号）：Passw0rd!2026
-- 已按 BCrypt（cost=10）落库，任何环境都不得把该口令用于真实业务。
--
-- 依赖：必须先执行 schema.sql。
-- 幂等：本脚本可重复执行。各段均以业务唯一键（username / asset_code /
--       severity_code）为冲突判定，命中则覆盖为基线值，不会因重复执行
--       触发 uk_* 唯一键冲突，也无需先 DROP DATABASE。
--       注意：“覆盖为基线值”意味着重跑会把演示库里改过的口令、角色、
--       资产状态与分级阈值恢复成初始状态——这正是 seed 的预期语义，
--       但联调中请勿在有价值的临时数据上随手重跑。
--       例外：第 4 节样例工单的子表（评估/处置/状态日志）没有业务唯一键，
--       改为按工单号先精确删除再整体重建，结论同样是可重复执行。
-- 语法：ON DUPLICATE KEY UPDATE 统一使用 VALUES(col) 函数引用待插入值。
--       统一基线库 MySQL 8.0.46 仍支持该写法（自 8.0.20 起标记 deprecated，执行时会输出
--       告警，不影响结果），同时向后兼容 8.0.x；未采用 8.0.19+ 的 AS new 行别名，
--       是为了兼容机房可能存在的早期 8.0 小版本。
-- =====================================================================

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 账号：4 名上报人、4 名评估师、2 名管理员（共 10 条）
--    双管理员（m1/m2）用于验证「最后一名启用管理员保护」（QA-06）。
-- ---------------------------------------------------------------------
INSERT INTO sys_user (username, password_hash, real_name, role, department, phone, status, token_version, created_at, updated_at)
VALUES ('r1', '$2b$10$6XO.9wdZ5sYkSY27kIWaRuoj5oZsvTfndijzdqlk5haMOdrWHMbbm', '上报人一号', 'REPORTER', '信息中心', '13800000001', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('r2', '$2b$10$MRWu1AhS/GbvZ1AkHNxQK.WS6GG/HqK9Dk3ZYUhCERVz7D.awTR8.', '上报人二号', 'REPORTER', '教务处', '13800000002', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('r3', '$2b$10$q9YnacwuJewWPHuMT93t3eyE7IoAb3VzwdALyXCIcfKn5nnVhthTq', '上报人三号', 'REPORTER', '图书馆', '13800000007', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('r4', '$2b$10$qwOKyGFRFIPNpvsogs0jJONRSuA0gKsw4nNwVlxeJe5CvnM/RtdSq', '上报人四号', 'REPORTER', '科研处', '13800000008', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a1', '$2b$10$aCpqv9JohLWjFEW8h7Ui9e5y.OPmg3xPSpFBpJB/vK1R/7ozk7ZNW', '评估师一号', 'ANALYST', '运维组', '13800000003', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a2', '$2b$10$Z6r5a0H6k4Q53mV3pQfKYe5KbccS0E6nmZuvJy.WdxxV1Pn/z7rS6', '评估师二号', 'ANALYST', '运维组', '13800000004', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a3', '$2b$10$JJX4Ezi2Hy.Ol/z2E0ba6ue6zEqp5CKaZORi.TrFybMtkA0v56MFe', '评估师三号', 'ANALYST', '网络与安全组', '13800000009', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a4', '$2b$10$8.5OBsPWx5.sdOxpHG3stOuOqJRdDBiQJE3i3ZMIN1NabbW2Jyr.6', '评估师四号', 'ANALYST', '数据平台组', '13800000010', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('m1', '$2b$10$WTYTH09zy4YBh2ryQS/X1em34aLeUPDZGByI.z79T7al1Yd4TCRBq', '管理员一号', 'ADMIN', '信息中心', '13800000005', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('m2', '$2b$10$AceUUwaOqlli/Jt/1EtuKOfpEi1Bg3bkM.J4Kr4UhNBeTpyf4giOS', '管理员二号', 'ADMIN', '信息中心', '13800000006', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    real_name     = VALUES(real_name),
    role          = VALUES(role),
    department    = VALUES(department),
    phone         = VALUES(phone),
    status        = VALUES(status),
    token_version = VALUES(token_version),
    updated_at    = UTC_TIMESTAMP(6);

-- ---------------------------------------------------------------------
-- 2. 业务资产：8 项启用 + 2 项停用（共 10 条）
--    停用项（AST-003、AST-010）用于验证：非管理员看不到、按 ID 直读返回 40401、
--    基于它无法新建工单，但存量工单仍可流转（QA-07 / QA-09）。
-- ---------------------------------------------------------------------
INSERT INTO biz_asset (asset_code, asset_name, category, criticality, owner_name, sla_response_min, status, created_at, updated_at)
VALUES ('AST-001', '校园统一认证平台', '统一认证', 5, '张运维', 15, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-002', '教务管理系统', '教务', 4, '李教务', 30, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-003', '财务报销系统', '财务', 3, '王财务', 60, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-004', '校园一卡通消费平台', '一卡通', 5, '赵支付', 15, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-005', '校园无线网认证服务', '校园网', 5, '陈网络', 15, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-006', '在线教学与课程平台', '教学', 4, '周教学', 30, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-007', '图书馆借阅检索系统', '图书', 3, '吴图书', 60, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-008', '科研经费管理系统', '科研', 3, '郑科研', 60, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-009', '校园邮件服务平台', '办公', 4, '孙邮件', 30, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-010', '旧版迎新报到系统', '学工', 2, '钱学工', 120, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
ON DUPLICATE KEY UPDATE
    asset_name       = VALUES(asset_name),
    category         = VALUES(category),
    criticality      = VALUES(criticality),
    owner_name       = VALUES(owner_name),
    sla_response_min = VALUES(sla_response_min),
    status           = VALUES(status),
    updated_at       = UTC_TIMESTAMP(6);

-- ---------------------------------------------------------------------
-- 3. 分级规则字典：P0-P3 连续覆盖 0-100（闭区间）
--    85-100 / 65-84 / 40-64 / 0-39，与需求规格「推荐初始分级阈值」一致。
--    注意：本段频繁重跑会改写阈值；历史工单已固化的分级快照不受影响
--    （QA-08 要求更新规则后不得重算历史快照）。
-- ---------------------------------------------------------------------
INSERT INTO biz_severity_rule (severity_code, severity_name, score_min, score_max, sla_resolve_hours, ai_prompt_hint, updated_at)
VALUES ('P0', '灾难级', 85, 100, 4, '全局中断或核心数据损坏，影响全校业务，需立即启动应急响应', UTC_TIMESTAMP(6)),
       ('P1', '严重级', 65, 84, 8, '核心功能受损或大面积不可用，需当日修复', UTC_TIMESTAMP(6)),
       ('P2', '较重级', 40, 64, 24, '局部功能异常，存在可用绕过方案', UTC_TIMESTAMP(6)),
       ('P3', '一般级', 0, 39, 72, '轻微异常或性能轻微下降，可排期处理', UTC_TIMESTAMP(6))
ON DUPLICATE KEY UPDATE
    severity_name     = VALUES(severity_name),
    score_min         = VALUES(score_min),
    score_max         = VALUES(score_max),
    sla_resolve_hours = VALUES(sla_resolve_hours),
    ai_prompt_hint    = VALUES(ai_prompt_hint),
    updated_at        = UTC_TIMESTAMP(6);

-- ---------------------------------------------------------------------
-- 3.5 本地规则评分默认配置（资产重要度 1–5 基础分 + 三档信号词加分）
-- ---------------------------------------------------------------------
INSERT INTO biz_local_scoring_rule (id, config_json, updated_at)
VALUES (1, CAST('{
  "assetScores": [
    {"criticality": 1, "score": 0},
    {"criticality": 2, "score": 10},
    {"criticality": 3, "score": 20},
    {"criticality": 4, "score": 30},
    {"criticality": 5, "score": 40}
  ],
  "signalTiers": [
    {
      "bonus": 60,
      "keywords": ["全面不可用", "全校断网", "数据损坏", "宕机"],
      "affectedScope": "全局或核心业务大面积不可用",
      "rootCauseGuess": "疑似核心组件或基础设施故障（数据库 / 网络 / 机房）",
      "mitigationSteps": "立即启动应急响应：通知值班负责人与业务方，切换备用链路，保留现场日志与监控快照"
    },
    {
      "bonus": 35,
      "keywords": ["核心接口超时", "部分不可用", "登录失败"],
      "affectedScope": "核心功能大面积不可用，存在大量用户受影响",
      "rootCauseGuess": "疑似接入层或应用服务异常（进程退出、连接池耗尽、网关错误）",
      "mitigationSteps": "检查服务进程与依赖组件状态，必要时重启节点，观察连接数与错误率变化"
    },
    {
      "bonus": 15,
      "keywords": ["偶发超时", "响应慢"],
      "affectedScope": "局部功能异常或性能下降，存在可用绕过方案",
      "rootCauseGuess": "疑似局部服务或数据异常（慢查询、单节点故障、配置错误）",
      "mitigationSteps": "查看应用与数据库日志定位异常接口，扩容或回滚最近一次变更"
    }
  ]
}' AS JSON), UTC_TIMESTAMP(6))
ON DUPLICATE KEY UPDATE
    config_json = VALUES(config_json),
    updated_at  = UTC_TIMESTAMP(6);

-- =====================================================================
-- 4. 样例工单：验收清单 §4「统计样例与可复算结果」的固定样本（成员 B 维护）
--
-- 这一节不是"随便造点数据"，而是与《验收清单》§4 表格逐格对应的可复算夹具：
--
--   样本  资产    状态            最终等级/快照  影响分  恢复耗时   评估耗时(毫秒)
--   E1    AST-001 CLOSED          P1 / P1        70      600 s      120、180
--   E2    AST-001 RESOLVED        P2 / P1        75      1200 s     300
--   E3    AST-002 PENDING_TRIAGE  null / null     —       —          400
--   E4    AST-002 REJECTED        null / null     —       —          500
--   E5    AST-001 CANCELLED       null / null     —       —          600
--
--   统计窗口 [2026-01-01T01:00:00Z, 02:00:00Z)：
--     · E1 的 created_at 恰好等于左边界 01:00:00，用于验证区间"含左"；
--     · X1 的 created_at 恰好等于右边界 02:00:00，用于验证区间"不含右"
--       （它挂在已停用的 AST-003 上，同时充当设计方案所述"存量工单随资产停用仍可流转"的场景）。
--
--   仅按本节原始样例可复算出：
--     QA-24 severity-summary  → P1+CLOSED(1, 70.00)、P2+RESOLVED(1, 75.00)
--     QA-25 high-risk-assets  → AST-001: 2 单 / 2 单已解决 / 900.00 秒
--                               AST-002: 1 单 / 0 单已解决 / null
--     QA-26 ai-adoption-rate  → triagedCount=2、matchedCount=1（仅 E1 一致）
--                               assessmentCount=6、avgLatencyMs=350.00
--
-- 幂等策略：子表（评估/处置/状态日志）没有业务唯一键，登记不出可用于
--   ON DUPLICATE KEY UPDATE 的冲突键，因此先按 incident_no 精确删除这 6 张
--   样本工单及其子表记录，再整体重建。删除范围被限定在下列 6 个工单号内，
--   不会影响联调过程中新建的工单。
--
-- 已知口径差异（请团队确认，不要默默改）：
--   E3/E4/E5 的 ai_severity 与 impact_score 保持 NULL，是为了与验收清单表格逐格一致；
--   而 INC-01 要求"经接口上报时把首次评估的建议等级与影响分同步到主表"。
--   二者并不冲突：这 3 张是手工构造的历史存量样本，不代表上报接口的行为。
--   若希望样本也满足 INC-01，把这两列改成各自首次评估的 (P3,30)/(P2,45)/(P1,70) 即可，
--   上述三个报表的期望值不变（它们只依赖 final_severity、resolved_at 与评估记录条数）。
--
-- 本节保留原始样例。第 5 节补入 E6 和窗口外样例，以第 6 节为最终验收口径。
-- =====================================================================

START TRANSACTION;
-- 4.1 解析演示账号与资产主键（避免硬编码自增 ID）
SET @r1 = (SELECT id FROM sys_user WHERE username = 'r1');
SET @r2 = (SELECT id FROM sys_user WHERE username = 'r2');
SET @a1 = (SELECT id FROM sys_user WHERE username = 'a1');
SET @a2 = (SELECT id FROM sys_user WHERE username = 'a2');
SET @m1 = (SELECT id FROM sys_user WHERE username = 'm1');
SET @ast1 = (SELECT id FROM biz_asset WHERE asset_code = 'AST-001');  -- 资产 A
SET @ast2 = (SELECT id FROM biz_asset WHERE asset_code = 'AST-002');  -- 资产 B
SET @ast3 = (SELECT id FROM biz_asset WHERE asset_code = 'AST-003');  -- 已停用，承载 X1

-- 4.2 清理旧样本（先删子表，避免外键约束报错；范围仅限这 6 个工单号）
DELETE FROM biz_ai_discussion
WHERE incident_id IN (SELECT id FROM biz_incident WHERE incident_no IN
      ('INC20260101-E1A1A', 'INC20260101-E2A2A', 'INC20260101-E3B3B',
       'INC20260101-E4B4B', 'INC20260101-E5A5A', 'INC20260101-X9999'));

DELETE FROM biz_incident_action
WHERE incident_id IN (SELECT id FROM biz_incident WHERE incident_no IN
      ('INC20260101-E1A1A', 'INC20260101-E2A2A', 'INC20260101-E3B3B',
       'INC20260101-E4B4B', 'INC20260101-E5A5A', 'INC20260101-X9999'));

DELETE FROM biz_ai_assessment
WHERE incident_id IN (SELECT id FROM biz_incident WHERE incident_no IN
      ('INC20260101-E1A1A', 'INC20260101-E2A2A', 'INC20260101-E3B3B',
       'INC20260101-E4B4B', 'INC20260101-E5A5A', 'INC20260101-X9999'));

DELETE FROM biz_incident_status_log
WHERE incident_id IN (SELECT id FROM biz_incident WHERE incident_no IN
      ('INC20260101-E1A1A', 'INC20260101-E2A2A', 'INC20260101-E3B3B',
       'INC20260101-E4B4B', 'INC20260101-E5A5A', 'INC20260101-X9999'));

DELETE FROM biz_incident
WHERE incident_no IN ('INC20260101-E1A1A', 'INC20260101-E2A2A', 'INC20260101-E3B3B',
                      'INC20260101-E4B4B', 'INC20260101-E5A5A', 'INC20260101-X9999');

-- 4.3 工单主记录
--     version 与状态严格对应：建单 0，每次成功流转 +1。
--     E1 走完 5 次流转（认领/开始/提请/验证/归档）→ version 5；
--     E2 停在 RESOLVED，4 次流转 → version 4；
--     E4/E5 各 1 次流转 → version 1；E3/X1 未流转 → version 0。
--     dedup_key 为固定样本的合成摘要（历史存量数据不是由运行期公式生成的；
--     运行期公式见 DedupKeyFactory，与本节无关）。
INSERT INTO biz_incident
    (incident_no, title, description, asset_id, reporter_id, assignee_id,
     ai_severity, impact_score, final_severity, reference_assessment_id, triage_reason,
     status, dedup_key, version, occurred_at, created_at, resolved_at, updated_at)
VALUES
    ('INC20260101-E1A1A', '统一认证平台登录全部失败',
     '全校师生访问统一认证平台时页面返回 502，所有业务系统均无法登录。',
     @ast1, @r1, @a1, 'P1', 70, 'P1', NULL, NULL,
     'CLOSED', SHA2('seed:E1', 256), 5,
     '2026-01-01 01:00:00.000000', '2026-01-01 01:00:00.000000',
     '2026-01-01 01:10:00.000000', '2026-01-01 01:20:00.000000'),

    ('INC20260101-E2A2A', '教务系统选课页面无法打开',
     '选课高峰时段教务系统选课页白屏，学生无法提交选课申请。',
     @ast1, @r2, @a2, 'P1', 75, 'P2', NULL,
     '建议 P1，但影响面仅限选课高峰期且已有备用选课入口，降为 P2',
     'RESOLVED', SHA2('seed:E2', 256), 4,
     '2026-01-01 01:05:00.000000', '2026-01-01 01:06:00.000000',
     '2026-01-01 01:25:00.000000', '2026-01-01 01:25:00.000000'),

    ('INC20260101-E3B3B', '教务系统成绩查询超时',
     '教务系统成绩查询接口响应超过 30 秒后超时，暂未影响其他功能。',
     @ast2, @r1, NULL, NULL, NULL, NULL, NULL, NULL,
     'PENDING_TRIAGE', SHA2('seed:E3', 256), 0,
     '2026-01-01 01:14:00.000000', '2026-01-01 01:15:00.000000',
     NULL, '2026-01-01 01:15:00.000000'),

    ('INC20260101-E4B4B', '财务报销系统附件上传失败（误报）',
     '报销单附件上传提示失败，经核查为浏览器缓存导致，非系统故障。',
     @ast2, @r2, NULL, NULL, NULL, NULL, NULL, NULL,
     'REJECTED', SHA2('seed:E4', 256), 1,
     '2026-01-01 01:29:00.000000', '2026-01-01 01:30:00.000000',
     NULL, '2026-01-01 01:35:00.000000'),

    ('INC20260101-E5A5A', '统一认证短信验证码收不到',
     '部分用户反馈二次认证短信验证码延迟到达，等待后自行恢复。',
     @ast1, @r1, NULL, NULL, NULL, NULL, NULL, NULL,
     'CANCELLED', SHA2('seed:E5', 256), 1,
     '2026-01-01 01:39:00.000000', '2026-01-01 01:40:00.000000',
     NULL, '2026-01-01 01:45:00.000000'),

    ('INC20260101-X9999', '财务报销系统首页加载缓慢（窗口右边界干扰样本）',
     '该工单创建时间恰好等于统计窗口右边界 02:00:00Z，用于验证区间不含右边界，不应被计入窗口报表。',
     @ast3, @r1, NULL, NULL, NULL, NULL, NULL, NULL,
     'PENDING_TRIAGE', SHA2('seed:X1', 256), 0,
     '2026-01-01 01:59:00.000000', '2026-01-01 02:00:00.000000', NULL,
     '2026-01-01 02:00:00.000000');

-- 4.4 评估记录：窗口内 6 条（120/180/300/400/500/600 毫秒，均值 350.00）
--     E1 有两条，按 (created_at, id) 升序的第一条（120 毫秒）即该工单首次评估，也是定级引用的那一条。
INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P1', 70,
       '全校统一认证入口不可用', '认证服务节点异常重启', '重启认证节点并观察连接数', 1, 120,
       '2026-01-01 01:00:05.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A';

INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P1', 70,
       '全校统一认证入口不可用', '认证服务节点异常重启', '复评确认影响面未扩大', 0, 180,
       '2026-01-01 01:01:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A';

INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P1', 75,
       '选课高峰期部分学生无法进入选课页', '选课服务连接池耗尽', '扩容连接池并回归验证', 0, 300,
       '2026-01-01 01:06:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A';

INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P3', 30,
       '成绩查询单项接口超时', '待确认', '待确认', 0, 400,
       '2026-01-01 01:15:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E3B3B';

INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P2', 45,
       '报销单附件上传', '浏览器缓存导致误报', '引导用户清理缓存后重试', 0, 500,
       '2026-01-01 01:30:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E4B4B';

INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P1', 70,
       '部分用户二次认证短信延迟', '短信通道拥塞', '切换备用短信通道', 0, 600,
       '2026-01-01 01:40:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E5A5A';

-- 窗口右边界干扰样本的评估记录（02:00:10Z，位于窗口外，不应被统计）
INSERT INTO biz_ai_assessment
    (incident_id, engine_type, model_name, suggested_severity, impact_score,
     affected_scope, root_cause_guess, mitigation_steps, is_adopted, latency_ms, created_at)
SELECT i.id, 'RULE_FALLBACK', NULL, 'P3', 20,
       '财务报销系统首页', '待确认', '待确认', 0, 250,
       '2026-01-01 02:00:10.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-X9999';

-- 4.5 回填定级快照：E1、E2 的 reference_assessment_id 指向各自首次评估
UPDATE biz_incident i
SET i.reference_assessment_id = (SELECT a.id FROM biz_ai_assessment a
                                 WHERE a.incident_id = i.id
                                 ORDER BY a.created_at ASC, a.id ASC LIMIT 1)
WHERE i.incident_no IN ('INC20260101-E1A1A', 'INC20260101-E2A2A');

-- 4.6 处置记录：覆盖排查（DIAGNOSE）、缓解（MITIGATE）及提请验证同事务写入的修复（REPAIR）
INSERT INTO biz_incident_action
    (incident_id, operator_id, action_type, action_detail, cost_minutes,
     verify_method, expected_result, created_at)
SELECT i.id, @a1, 'DIAGNOSE',
       '排查网关 502 日志，确认 auth-node-2 线程池耗尽导致健康探活连续超时。', 2,
       NULL, NULL, '2026-01-01 01:03:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A';

INSERT INTO biz_incident_action
    (incident_id, operator_id, action_type, action_detail, cost_minutes,
     verify_method, expected_result, created_at)
SELECT i.id, @a1, 'REPAIR',
       '重启认证服务节点 auth-node-2，连接数恢复至正常水位。', 3,
       '使用 r1 账号在统一认证平台登录并访问三个业务系统',
       '三个业务系统均能正常登录，响应时间小于 2 秒',
       '2026-01-01 01:06:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A';

INSERT INTO biz_incident_action
    (incident_id, operator_id, action_type, action_detail, cost_minutes,
     verify_method, expected_result, created_at)
SELECT i.id, @a2, 'MITIGATE',
       '临时开启备用选课只读入口并限流非核心查询，降低主库连接压力。', 2,
       NULL, NULL, '2026-01-01 01:09:30.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A';

INSERT INTO biz_incident_action
    (incident_id, operator_id, action_type, action_detail, cost_minutes,
     verify_method, expected_result, created_at)
SELECT i.id, @a2, 'REPAIR',
       '选课服务连接池上限由 50 调整为 200，并开启慢查询日志。', 5,
       '选课高峰时段连续提交 100 次选课请求',
       '请求成功率 100%，P99 响应时间小于 1 秒',
       '2026-01-01 01:12:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A';

-- 4.7 状态变更日志：主线 6 条（E1）、RESOLVED 5 条（E2）、驳回/撤回各 2 条、待分诊各 1 条
INSERT INTO biz_incident_status_log
    (incident_id, from_status, to_status, operator_id, remark, created_at)
SELECT i.id, NULL, 'PENDING_TRIAGE', @r1, NULL, '2026-01-01 01:00:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, 'PENDING_TRIAGE', 'TRIAGED', @a1, '按首次评估定级 P1', '2026-01-01 01:02:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, 'TRIAGED', 'IN_PROGRESS', @a1, '开始排查认证服务', '2026-01-01 01:03:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, 'IN_PROGRESS', 'PENDING_VERIFY', @a1, '已重启节点，提请复测', '2026-01-01 01:06:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, 'PENDING_VERIFY', 'RESOLVED', @r1, '复测通过，登录恢复正常', '2026-01-01 01:10:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, 'RESOLVED', 'CLOSED', @m1, '复盘归档，纳入月度稳定性报告', '2026-01-01 01:20:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E1A1A'
UNION ALL
SELECT i.id, NULL, 'PENDING_TRIAGE', @r2, NULL, '2026-01-01 01:06:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A'
UNION ALL
SELECT i.id, 'PENDING_TRIAGE', 'TRIAGED', @a2,
       '建议 P1，但影响面仅限选课高峰期且已有备用入口，降为 P2', '2026-01-01 01:08:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A'
UNION ALL
SELECT i.id, 'TRIAGED', 'IN_PROGRESS', @a2, '排查选课服务连接池', '2026-01-01 01:09:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A'
UNION ALL
SELECT i.id, 'IN_PROGRESS', 'PENDING_VERIFY', @a2, '扩容完成，提请复测', '2026-01-01 01:12:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A'
UNION ALL
SELECT i.id, 'PENDING_VERIFY', 'RESOLVED', @r2, '复测通过，选课提交正常', '2026-01-01 01:25:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E2A2A'
UNION ALL
SELECT i.id, NULL, 'PENDING_TRIAGE', @r1, NULL, '2026-01-01 01:15:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E3B3B'
UNION ALL
SELECT i.id, NULL, 'PENDING_TRIAGE', @r2, NULL, '2026-01-01 01:30:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E4B4B'
UNION ALL
SELECT i.id, 'PENDING_TRIAGE', 'REJECTED', @a1, '经核查为浏览器缓存导致的误报，非系统故障',
       '2026-01-01 01:35:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E4B4B'
UNION ALL
SELECT i.id, NULL, 'PENDING_TRIAGE', @r1, NULL, '2026-01-01 01:40:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E5A5A'
UNION ALL
SELECT i.id, 'PENDING_TRIAGE', 'CANCELLED', @r1, '短信通道已自行恢复，撤回报单',
       '2026-01-01 01:45:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-E5A5A'
UNION ALL
SELECT i.id, NULL, 'PENDING_TRIAGE', @r1, NULL, '2026-01-01 02:00:00.000000'
FROM biz_incident i WHERE i.incident_no = 'INC20260101-X9999';

COMMIT;

-- 5. E6 及五张窗口外工单，保留第 4 节的右端点 X1。
START TRANSACTION;
DROP TEMPORARY TABLE IF EXISTS demo_cases;
CREATE TEMPORARY TABLE demo_cases (
    n INT PRIMARY KEY, asset_code VARCHAR(32), created DATETIME, state VARCHAR(20),
    suggestion VARCHAR(4), score INT, severity VARCHAR(4), latency INT, step_no INT
) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
INSERT INTO demo_cases VALUES
(6,'AST-002','2026-01-01 01:25:00','IN_PROGRESS','P2',50,'P2',700,2),
(8,'AST-002','2026-01-02 03:00:00','TRIAGED','P0',95,'P0',110,1),
(9,'AST-001','2026-01-02 04:00:00','PENDING_VERIFY','P3',35,'P3',130,3),
(10,'AST-002','2026-01-02 05:00:00','PENDING_TRIAGE','P1',80,NULL,160,0),
(11,'AST-001','2026-01-02 06:00:00','IN_PROGRESS','P1',70,'P1',140,2),
(12,'AST-002','2026-01-02 07:00:00','PENDING_VERIFY','P2',45,'P2',150,3);

DELETE d FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(d.n,2,'0'));
SET @admin_id = (SELECT id FROM sys_user WHERE username='m1');
SET @analyst_id = (SELECT id FROM sys_user WHERE username='a1');
INSERT INTO biz_incident (incident_no,title,description,asset_id,reporter_id,assignee_id,
    ai_severity,impact_score,final_severity,triage_reason,status,dedup_key,version,
    occurred_at,created_at,resolved_at,updated_at)
SELECT CONCAT('INC-DEMO-E',LPAD(n,2,'0')), CONCAT(a.asset_name,'访问异常 #',n),
    '演示数据：用户间歇性无法打开页面，请核实影响范围。',a.id,r.id,
    IF(severity IS NULL,NULL,analyst.id),suggestion,score,severity,
    IF(severity<>suggestion,'复核后确认仅影响部分用户',NULL),state,SHA2(CONCAT('demo-',n),256),step_no,
    created,created,IF(n IN (1,2),TIMESTAMPADD(SECOND,n*600,created),NULL),
    TIMESTAMPADD(SECOND,CASE n WHEN 1 THEN 660 WHEN 2 THEN 1200 ELSE step_no*60 END,created)
FROM demo_cases d JOIN biz_asset a ON a.asset_code=d.asset_code
JOIN sys_user r ON r.username=IF(MOD(n,2)=1,'r1','r2')
JOIN sys_user analyst ON analyst.username=IF(MOD(n,2)=1,'a1','a2');

INSERT INTO biz_ai_assessment (incident_id,engine_type,suggested_severity,impact_score,
    affected_scope,root_cause_guess,mitigation_steps,is_adopted,latency_ms,created_at)
SELECT i.id,'RULE_FALLBACK',suggestion,score,'待确认','待确认','核实服务状态',
    IF(severity=suggestion,1,0),latency,created
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'));

UPDATE biz_incident i JOIN demo_cases d ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
JOIN biz_ai_assessment a ON a.incident_id=i.id
SET i.reference_assessment_id=a.id WHERE severity IS NOT NULL;


INSERT INTO biz_incident_status_log (incident_id,from_status,to_status,operator_id,remark,created_at)
SELECT i.id,ELT(s,'PENDING_TRIAGE','TRIAGED','IN_PROGRESS','PENDING_VERIFY','RESOLVED'),
    IF(s=step_no,state,ELT(s+1,'PENDING_TRIAGE','TRIAGED','IN_PROGRESS','PENDING_VERIFY','RESOLVED')),
    CASE WHEN s IN (0,4) OR state='CANCELLED' THEN reporter_id WHEN s=5 THEN @admin_id
         ELSE COALESCE(assignee_id,@analyst_id) END,
    CASE WHEN s=1 AND state='REJECTED' THEN '重复报障' WHEN s=1 AND state='CANCELLED' THEN '用户撤回'
         WHEN s=1 THEN triage_reason WHEN s=4 THEN '复测通过' WHEN s=5 THEN '已复核' END,
    CASE WHEN s=4 THEN resolved_at WHEN s=5 THEN i.updated_at ELSE TIMESTAMPADD(MINUTE,s,created) END
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
JOIN (SELECT 0 s UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) steps
ON s<=step_no ORDER BY n,s;

INSERT INTO biz_incident_action (incident_id,operator_id,action_type,action_detail,cost_minutes,verify_method,expected_result,created_at)
SELECT i.id,assignee_id,'NOTIFY','已同步值班群与业务负责人并跟踪影响面',1,NULL,NULL,created+INTERVAL 1 MINUTE
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
WHERE step_no>=1;

INSERT INTO biz_incident_action (incident_id,operator_id,action_type,action_detail,cost_minutes,verify_method,expected_result,created_at)
SELECT i.id,assignee_id,'DIAGNOSE','核查网关错误日志与数据库慢查询，定位异常接口',4,NULL,NULL,created+INTERVAL 2 MINUTE
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
WHERE step_no>=2;

INSERT INTO biz_incident_action (incident_id,operator_id,action_type,action_detail,cost_minutes,verify_method,expected_result,created_at)
SELECT i.id,assignee_id,'REPAIR','恢复服务并检查监控',5,'重新访问业务首页','页面正常显示',created+INTERVAL 3 MINUTE
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
WHERE step_no>=3;
DROP TEMPORARY TABLE demo_cases;
COMMIT;

-- 6. 窗口自检：A 2 单、2 恢复样本、900 秒，B 2 单、0 恢复样本。
-- 7 条评估均值 400 毫秒，3 单已定级，其中 2 单一致。
SELECT a.asset_code,
       COUNT(*)                                                            AS incident_count,
       SUM(CASE WHEN i.status IN ('RESOLVED', 'CLOSED') THEN 1 ELSE 0 END)  AS resolved_samples,
       ROUND(AVG(CASE WHEN i.status IN ('RESOLVED', 'CLOSED')
                      THEN TIMESTAMPDIFF(SECOND, i.occurred_at, i.resolved_at) END), 2) AS avg_recovery_seconds
FROM biz_incident i
         JOIN biz_asset a ON a.id = i.asset_id
WHERE i.created_at >= '2026-01-01 01:00:00' AND i.created_at < '2026-01-01 02:00:00'
  AND i.status NOT IN ('REJECTED', 'CANCELLED')
GROUP BY a.asset_code, a.id
ORDER BY incident_count DESC, a.id ASC;

SELECT COUNT(*) AS assessment_count,
       ROUND(AVG(latency_ms), 2) AS avg_latency_ms
FROM biz_ai_assessment a
         JOIN biz_incident i ON i.id = a.incident_id
WHERE i.created_at >= '2026-01-01 01:00:00.000000'
  AND i.created_at <  '2026-01-01 02:00:00.000000';

SELECT COUNT(*) AS triaged_count,
       SUM(CASE WHEN i.final_severity = i.ai_severity THEN 1 ELSE 0 END) AS matched_count
FROM biz_incident i
WHERE i.created_at >= '2026-01-01 01:00:00.000000'
  AND i.created_at <  '2026-01-01 02:00:00.000000'
  AND i.final_severity IS NOT NULL;
