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
-- 4. 样例工单（由成员 B / C 追加）
--    seed.sql 中的工单必须满足：外键自洽、时间先后自洽、
--    且覆盖 PENDING_TRIAGE / TRIAGED / IN_PROGRESS / PENDING_VERIFY /
--    RESOLVED / CLOSED / REJECTED / CANCELLED 各分支。
--    统计报表复算样本（E1-E5）需落在 2026-01-01T01:00:00Z ~ 02:00:00Z 窗口内。
--    追加本段时请沿用上面的幂等写法：以 incident_no 为冲突键，
--    附 ON DUPLICATE KEY UPDATE，保证整份脚本可重复执行。
-- ---------------------------------------------------------------------
