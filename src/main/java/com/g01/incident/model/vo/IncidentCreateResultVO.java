package com.g01.incident.model.vo;

import com.g01.incident.model.entity.Incident;

/**
 * 正式上报的响应视图（契约 #15）：工单摘要 + 首次评估对象 {@code assessment}。
 *
 * <p>单独建类型而不是复用 {@link IncidentSummaryVO}，是为了让首次评估只在这一个接口出现，
 * 避免后续状态流转接口误带评估载荷。
 */
public class IncidentCreateResultVO extends IncidentSummaryVO {

    private AssessmentVO assessment;

    public static IncidentCreateResultVO of(Incident incident, AssessmentVO assessment) {
        IncidentCreateResultVO vo = new IncidentCreateResultVO();
        vo.setId(incident.getId());
        vo.setIncidentNo(incident.getIncidentNo());
        vo.setTitle(incident.getTitle());
        vo.setStatus(incident.getStatus());
        vo.setAssetId(incident.getAssetId());
        vo.setReporterId(incident.getReporterId());
        vo.setAssigneeId(incident.getAssigneeId());
        vo.setAiSeverity(incident.getAiSeverity());
        vo.setImpactScore(incident.getImpactScore());
        vo.setFinalSeverity(incident.getFinalSeverity());
        vo.setOccurredAt(incident.getOccurredAt());
        vo.setCreatedAt(incident.getCreatedAt());
        vo.setResolvedAt(incident.getResolvedAt());
        vo.setVersion(incident.getVersion());
        vo.assessment = assessment;
        return vo;
    }

    public AssessmentVO getAssessment() {
        return assessment;
    }
}
