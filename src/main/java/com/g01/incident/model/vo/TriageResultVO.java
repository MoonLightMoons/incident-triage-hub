package com.g01.incident.model.vo;

import com.g01.incident.model.entity.Incident;

/**
 * 认领定级（#19）的响应：工单摘要 + 本次锁定的定级快照。
 *
 * <p>契约要求 #19 除摘要外还要返回"定级快照"，其中 {@code referenceAssessmentId} 指明本次引用的评估记录，
 * {@code triageReason} 是人工改级时填写的原因。二者在普通摘要里没有，因此单独定义本类型。
 *
 * <p>快照语义：定级时写入的 {@code aiSeverity} / {@code impactScore} / {@code finalSeverity} /
 * {@code referenceAssessmentId} 一经锁定，不因后续复评而改写。
 */
public class TriageResultVO extends IncidentSummaryVO {

    private Long referenceAssessmentId;
    private String triageReason;

    /** 由实体映射：摘要字段取自父类，快照字段单独补齐。 */
    public static TriageResultVO of(Incident incident) {
        IncidentSummaryVO base = IncidentSummaryVO.of(incident);
        TriageResultVO vo = new TriageResultVO();
        vo.setId(base.getId());
        vo.setIncidentNo(base.getIncidentNo());
        vo.setTitle(base.getTitle());
        vo.setStatus(base.getStatus());
        vo.setAssetId(base.getAssetId());
        vo.setReporterId(base.getReporterId());
        vo.setAssigneeId(base.getAssigneeId());
        vo.setAiSeverity(base.getAiSeverity());
        vo.setImpactScore(base.getImpactScore());
        vo.setFinalSeverity(base.getFinalSeverity());
        vo.setOccurredAt(base.getOccurredAt());
        vo.setCreatedAt(base.getCreatedAt());
        vo.setResolvedAt(base.getResolvedAt());
        vo.setVersion(base.getVersion());
        vo.setReferenceAssessmentId(incident.getReferenceAssessmentId());
        vo.setTriageReason(incident.getTriageReason());
        return vo;
    }

    public Long getReferenceAssessmentId() {
        return referenceAssessmentId;
    }

    public void setReferenceAssessmentId(Long referenceAssessmentId) {
        this.referenceAssessmentId = referenceAssessmentId;
    }

    public String getTriageReason() {
        return triageReason;
    }

    public void setTriageReason(String triageReason) {
        this.triageReason = triageReason;
    }
}
