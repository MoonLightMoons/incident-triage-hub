package com.g01.incident.service.port;

import com.g01.incident.common.PageResponse;
import com.g01.incident.model.vo.AssessmentVO;
import java.time.LocalDateTime;

/** 评估计算在写事务外进行。落库和采纳标记与对应的工单变更共用事务。 */
public interface AssessmentPort {

    /**
     * 执行一次评估（不上报、不落库）。禁止在数据库事务内调用。
     *
     * @param assetId     关联资产
     * @param title       已 strip 的标题
     * @param description 已 strip 的故障描述
     */
    AssessmentOutcome evaluate(long assetId, String title, String description);

    /** 历史工单可在资产停用后复评。 */
    AssessmentOutcome reassess(long assetId, String title, String description);

    /**
     * 在当前事务内落库一条评估记录，返回含自增主键的完整视图。
     *
     * @param incidentId 所属工单（首次评估时工单必须已插入并回填主键）
     * @param now        服务端 UTC 时间，来自注入的 {@code Clock}
     */
    AssessmentVO record(long incidentId, AssessmentOutcome outcome, LocalDateTime now);

    /** 按主键读取评估记录；不存在返回 {@code null}。 */
    AssessmentVO findById(long assessmentId);

    /** 该工单按 {@code created_at, id} 升序的第一条评估（即首次评估）；无记录返回 {@code null}。 */
    AssessmentVO findFirstOfIncident(long incidentId);

    /** 按工单分页查询评估历史，按 {@code created_at DESC, id DESC} 排序。 */
    PageResponse<AssessmentVO> pageOfIncident(long incidentId, long page, long size);

    /** 将评估记录标记为“已被定级引用且等级一致”（{@code is_adopted = 1}）。 */
    void markAdopted(long assessmentId);

    /**
     * 一次评估的产出。字段与《API 契约》§5「评估对象结构」一致，
     * 已落库后才会有 {@code id} / {@code createdAt} / {@code isAdopted}。
     */
    record AssessmentOutcome(
            String engineType,
            String modelName,
            String suggestedSeverity,
            int impactScore,
            String affectedScope,
            String rootCauseGuess,
            String mitigationSteps,
            int latencyMs
    ) {
    }
}
