package com.g01.incident.service.port;

import java.time.LocalDateTime;

/** 提请验证时在工单事务内写修复记录。日常追加和时间轴分别由 ActionService 和 TimelineService 处理。 */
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
