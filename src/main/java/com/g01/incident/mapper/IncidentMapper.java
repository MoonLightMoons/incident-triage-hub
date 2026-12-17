package com.g01.incident.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.vo.IncidentDetailRow;
import com.g01.incident.model.vo.IncidentSummaryVO;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Param;

/**
 * 工单主表 Mapper（成员 B 主责）。
 *
 * <p>约定：
 * <ul>
 *   <li>简单单表读写用 MyBatis-Plus 的 {@link BaseMapper}；</li>
 *   <li>所有状态流转一律走本接口手写的<b>条件更新</b>：{@code WHERE} 同时匹配
 *       {@code id}、前置 {@code status}、归属条件与 {@code version}，
 *       受影响行数为 0 即代表并发冲突或状态已变化，由服务层判定 {@code 40901} / {@code 40903}；</li>
 *   <li>{@link #selectForUpdate} 是冲突判定专用的<b>当前读</b>（{@code FOR UPDATE}），
 *       用于避免可重复读隔离级别下旧快照导致的误判。</li>
 * </ul>
 */
public interface IncidentMapper extends BaseMapper<Incident> {

    /** 当前读 + 行锁：冲突判定时读取最新已提交版本。 */
    Incident selectForUpdate(@Param("id") long id);

    /** 详情：一条 LEFT JOIN 带出资产摘要与上报人/处理人姓名，杜绝 N+1。 */
    IncidentDetailRow selectDetail(@Param("id") long id);

    /**
     * 列表检索：可见范围在 SQL 内先行注入，再叠加过滤条件，最后才由分页插件加 LIMIT。
     */
    IPage<IncidentSummaryVO> selectPage(IPage<IncidentSummaryVO> page,
                                        @Param("role") String role,
                                        @Param("userId") long userId,
                                        @Param("incidentNo") String incidentNo,
                                        @Param("title") String title,
                                        @Param("status") String status,
                                        @Param("finalSeverity") String finalSeverity,
                                        @Param("assetId") Long assetId,
                                        @Param("createdFrom") LocalDateTime createdFrom,
                                        @Param("createdTo") LocalDateTime createdTo);

    int updateDescription(@Param("id") long id,
                          @Param("reporterId") long reporterId,
                          @Param("version") int version,
                          @Param("description") String description,
                          @Param("updatedAt") LocalDateTime updatedAt);

    int triage(@Param("id") long id,
               @Param("version") int version,
               @Param("assigneeId") long assigneeId,
               @Param("finalSeverity") String finalSeverity,
               @Param("referenceAssessmentId") long referenceAssessmentId,
               @Param("triageReason") String triageReason,
               @Param("aiSeverity") String aiSeverity,
               @Param("impactScore") int impactScore,
               @Param("updatedAt") LocalDateTime updatedAt);

    int start(@Param("id") long id,
              @Param("assigneeId") long assigneeId,
              @Param("version") int version,
              @Param("updatedAt") LocalDateTime updatedAt);

    int submitVerify(@Param("id") long id,
                     @Param("assigneeId") long assigneeId,
                     @Param("version") int version,
                     @Param("updatedAt") LocalDateTime updatedAt);

    int verifyPass(@Param("id") long id,
                   @Param("reporterId") long reporterId,
                   @Param("version") int version,
                   @Param("resolvedAt") LocalDateTime resolvedAt);

    int verifyReject(@Param("id") long id,
                     @Param("reporterId") long reporterId,
                     @Param("version") int version,
                     @Param("updatedAt") LocalDateTime updatedAt);

    int reject(@Param("id") long id,
               @Param("version") int version,
               @Param("updatedAt") LocalDateTime updatedAt);

    int cancel(@Param("id") long id,
               @Param("reporterId") long reporterId,
               @Param("version") int version,
               @Param("updatedAt") LocalDateTime updatedAt);

    int close(@Param("id") long id,
              @Param("version") int version,
              @Param("updatedAt") LocalDateTime updatedAt);
}
