package com.g01.incident.service.port;

import com.g01.incident.common.PageResponse;
import com.g01.incident.model.vo.AssessmentVO;
import java.time.LocalDateTime;

/**
 * 评估能力的跨模块端口（<b>成员 C 负责实现，成员 B 只消费</b>）。
 *
 * <p>为什么要有这层接口：工单主线的三个关键节点需要评估数据——
 * <ul>
 *   <li>正式上报：写事务<b>之前</b>完成评估计算，写事务内落库首次评估；</li>
 *   <li>认领定级：读取被引用的评估记录，锁定建议等级与影响分快照，并回写采纳标记；</li>
 *   <li>工单详情：分页返回该工单的评估历史。</li>
 * </ul>
 * B 的事务编排只依赖本接口，C 交付真实规则引擎 / 外部模型适配后，只需提供一个
 * {@code AssessmentPort} 类型的 Spring Bean，{@code TemporaryCollaborationConfig}
 * 里的临时实现即自动让位（{@code @ConditionalOnMissingBean}）。
 *
 * <p><b>事务约定：</b>{@link #record}、{@link #markAdopted} 由 B 在写事务内调用，
 * 实现必须使用默认传播行为（{@code REQUIRED}），与工单、状态日志共享同一事务。
 * {@link #evaluate} 属于外部/耗时操作，必须在事务外调用，绝不允许持有数据库连接。
 */
public interface AssessmentPort {

    /**
     * 执行一次评估（不上报、不落库）。禁止在数据库事务内调用。
     *
     * @param assetId     关联资产
     * @param title       已 strip 的标题
     * @param description 已 strip 的故障描述
     */
    AssessmentOutcome evaluate(long assetId, String title, String description);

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
