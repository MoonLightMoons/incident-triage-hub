-- =====================================================================
-- 增量升级脚本：新增本地规则评分配置表，并扩展管理审计目标类型
-- 适用于已有数据库，保留全部既有业务数据。
-- =====================================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS biz_local_scoring_rule (
    id          BIGINT UNSIGNED NOT NULL COMMENT '固定主键 1',
    config_json JSON            NOT NULL COMMENT '资产重要度基础分与信号词档位配置',
    updated_at  DATETIME(6)     NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT ck_local_scoring_singleton CHECK (id = 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '本地规则评分配置';

INSERT IGNORE INTO biz_local_scoring_rule (id, config_json, updated_at)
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
}' AS JSON), UTC_TIMESTAMP(6));

-- 扩展管理审计表的 target_type 约束以支持 LOCAL_RULE
SET @has_ck = (
    SELECT COUNT(*)
    FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_admin_audit_log'
      AND CONSTRAINT_NAME = 'ck_audit_target'
);
SET @drop_sql = IF(@has_ck > 0, 'ALTER TABLE sys_admin_audit_log DROP CHECK ck_audit_target', 'SELECT 1');
PREPARE stmt FROM @drop_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE sys_admin_audit_log
    ADD CONSTRAINT ck_audit_target CHECK (target_type IN ('USER', 'ASSET', 'SEVERITY_RULE', 'LOCAL_RULE'));
