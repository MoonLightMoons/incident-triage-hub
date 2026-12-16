package com.g01.incident.mapper;

import com.g01.incident.model.vo.TimelineEntryVO;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 时间轴 Mapper（成员 B 主责，对应 ACT-02）。
 *
 * <p>要点：状态日志与处置记录分属两张表，必须在<b>数据库侧</b>合并后统一分页，
 * 否则要先取全量再在内存截断，既违背 NFR-04（分页在库侧完成），也会随记录增长而退化。
 */
public interface TimelineMapper {

    /** 合并查询：按 created_at 升序；同一时刻 ACTION 先于 STATUS；再按 id 升序。 */
    List<TimelineEntryVO> selectTimeline(@Param("incidentId") long incidentId,
                                         @Param("offset") long offset,
                                         @Param("size") long size);

    /** 总条数：两张表各自计数后相加，避免把 UNION 结果再包一层聚合。 */
    long countTimeline(@Param("incidentId") long incidentId);
}
