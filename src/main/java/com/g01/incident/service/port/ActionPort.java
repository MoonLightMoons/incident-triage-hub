package com.g01.incident.service.port;

import java.time.LocalDateTime;

/**
 * 应急处置记录的跨模块端口（<b>成员 C 负责实现，成员 B 只消费</b>）。
 *
 * <p>B 只在“提请验证”这一条路径上需要写处置记录：修复结论必须与
 * {@code IN_PROGRESS → PENDING_VERIFY} 的状态更新、状态日志在<b>同一事务</b>内原子提交，
 * 任何一步失败都必须整体回滚（验收用例 QA-18 依赖此行为）。
 *
 * <p>日常追加处置记录（{@code POST /api/incidents/{id}/actions}）与时间轴查询
 * 由 C 独立实现，不经过本端口。
 */
public interface ActionPort {

    /**
     * 在当前事务内写入一条 {@code REPAIR} 类型的处置记录。
     *
     * @return 新增记录的主键
     */
    long recordRepair(long incidentId,
                      long operatorId,
                      String repairSummary,
                      String verifyMethod,
                      String expectedResult,
                      Integer costMinutes,
                      LocalDateTime now);
}
