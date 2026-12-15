-- =====================================================================
-- T12 事件分级与影响评估助手 —— 开发/演示种子数据
--
-- 警告：仅限隔离的开发与联调环境使用；生产环境严禁执行本脚本。
--       生产部署只执行 schema.sql，再通过引导流程创建首个管理员。
--
-- 统一演示口令（全部 6 个账号）：Passw0rd!2026
-- 已按 BCrypt（cost=10）落库，任何环境都不得把该口令用于真实业务。
--
-- 依赖：必须先执行 schema.sql。
-- 幂等：本脚本可重复执行。各段均以业务唯一键（username / asset_code /
--       severity_code）为冲突判定，命中则覆盖为基线值，不会因重复执行
--       触发 uk_* 唯一键冲突，也无需先 DROP DATABASE。
--       注意：“覆盖为基线值”意味着重跑会把演示库里改过的口令、角色、
--       资产状态与分级阈值恢复成初始状态——这正是 seed 的预期语义，
--       但联调中请勿在有价值的临时数据上随手重跑。
-- 语法：ON DUPLICATE KEY UPDATE 统一使用 VALUES(col) 函数引用待插入值。
--       统一基线库 MySQL 8.4.13 仍支持该写法（自 8.0.20 起标记 deprecated，执行时会输出
--       告警，不影响结果），同时向后兼容 8.0.x；未采用 8.0.19+ 的 AS new 行别名，
--       是为了兼容机房可能存在的早期 8.0 小版本。
-- =====================================================================

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 账号：2 名上报人、2 名评估师、2 名管理员
--    双管理员用于验证「最后一名启用管理员保护」（QA-06）。
-- ---------------------------------------------------------------------
INSERT INTO sys_user (username, password_hash, real_name, role, department, phone, status, token_version, created_at, updated_at)
VALUES ('r1', '$2b$10$6XO.9wdZ5sYkSY27kIWaRuoj5oZsvTfndijzdqlk5haMOdrWHMbbm', '上报人一号', 'REPORTER', '信息中心', '13800000001', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('r2', '$2b$10$MRWu1AhS/GbvZ1AkHNxQK.WS6GG/HqK9Dk3ZYUhCERVz7D.awTR8.', '上报人二号', 'REPORTER', '教务处', '13800000002', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a1', '$2b$10$aCpqv9JohLWjFEW8h7Ui9e5y.OPmg3xPSpFBpJB/vK1R/7ozk7ZNW', '评估师一号', 'ANALYST', '运维组', '13800000003', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('a2', '$2b$10$Z6r5a0H6k4Q53mV3pQfKYe5KbccS0E6nmZuvJy.WdxxV1Pn/z7rS6', '评估师二号', 'ANALYST', '运维组', '13800000004', 1, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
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
-- 2. 业务资产：2 项启用 + 1 项停用
--    停用项（AST-003）用于验证：非管理员看不到、按 ID 直读返回 40401、
--    基于它无法新建工单，但存量工单仍可流转（QA-07 / QA-09）。
-- ---------------------------------------------------------------------
INSERT INTO biz_asset (asset_code, asset_name, category, criticality, owner_name, sla_response_min, status, created_at, updated_at)
VALUES ('AST-001', '校园统一认证平台', '统一认证', 5, '张运维', 15, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-002', '教务管理系统', '教务', 4, '李教务', 30, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
       ('AST-003', '财务报销系统', '财务', 3, '王财务', 60, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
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
-- 4. 仅补入缺失的演示单。E01–E06 为报表窗口，E07 位于右端点。
START TRANSACTION;
DROP TEMPORARY TABLE IF EXISTS demo_cases;
CREATE TEMPORARY TABLE demo_cases (
    n INT PRIMARY KEY, asset_code VARCHAR(32), created DATETIME, state VARCHAR(20),
    suggestion VARCHAR(4), score INT, severity VARCHAR(4), latency INT, step_no INT
) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
INSERT INTO demo_cases VALUES
(1,'AST-001','2026-01-01 01:00:00','CLOSED','P1',70,'P1',120,5),
(2,'AST-001','2026-01-01 01:05:00','RESOLVED','P1',75,'P2',300,4),
(3,'AST-002','2026-01-01 01:10:00','PENDING_TRIAGE','P3',30,NULL,400,0),
(4,'AST-002','2026-01-01 01:15:00','REJECTED','P2',55,NULL,500,1),
(5,'AST-001','2026-01-01 01:20:00','CANCELLED','P3',20,NULL,600,1),
(6,'AST-002','2026-01-01 01:25:00','IN_PROGRESS','P2',50,'P2',700,2),
(7,'AST-001','2026-01-01 02:00:00','PENDING_TRIAGE','P0',90,NULL,100,0),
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

INSERT INTO biz_ai_assessment (incident_id,engine_type,suggested_severity,impact_score,is_adopted,latency_ms,created_at)
SELECT i.id,'RULE_FALLBACK','P2',55,0,180,created+INTERVAL 150 SECOND
FROM demo_cases d JOIN biz_incident i ON i.incident_no='INC-DEMO-E01' WHERE n=1;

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

INSERT INTO biz_incident_action (incident_id,operator_id,action_type,action_detail,verify_method,expected_result,created_at)
SELECT i.id,assignee_id,'REPAIR','恢复服务并检查监控','重新访问业务首页','页面正常显示',created+INTERVAL 3 MINUTE
FROM demo_cases d JOIN biz_incident i ON i.incident_no=CONCAT('INC-DEMO-E',LPAD(n,2,'0'))
WHERE step_no>=3;
DROP TEMPORARY TABLE demo_cases;
COMMIT;
