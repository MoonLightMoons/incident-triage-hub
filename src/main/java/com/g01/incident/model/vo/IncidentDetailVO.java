package com.g01.incident.model.vo;

import com.g01.incident.common.PageResponse;
import java.time.LocalDateTime;

/**
 * 工单详情视图（契约 §4「工单详情结构」）。
 *
 * <p>在摘要基础上扩展：完整描述、关联资产摘要、上报人与当前处理人的显示名、
 * 分页评估历史、参考评估 ID 与定级理由。
 *
 * <p>隐私约束：协作者只暴露 {@code id} 与 {@code realName}，不得带出手机号、部门或账号状态。
 */
public class IncidentDetailVO {

    private Long id;
    private String incidentNo;
    private String title;
    private String description;
    private String status;
    private Long assetId;
    private Long reporterId;
    private Long assigneeId;
    private String aiSeverity;
    private Integer impactScore;
    private String finalSeverity;
    private Long referenceAssessmentId;
    private String triageReason;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    private Integer version;
    private AssetBrief asset;
    private UserBrief reporter;
    private UserBrief assignee;
    private PageResponse<AssessmentVO> assessments;

    /** 由扁平行对象组装；评估历史由服务层分页查询后注入。 */
    public static IncidentDetailVO from(IncidentDetailRow row) {
        IncidentDetailVO vo = new IncidentDetailVO();
        vo.id = row.getId();
        vo.incidentNo = row.getIncidentNo();
        vo.title = row.getTitle();
        vo.description = row.getDescription();
        vo.status = row.getStatus();
        vo.assetId = row.getAssetId();
        vo.reporterId = row.getReporterId();
        vo.assigneeId = row.getAssigneeId();
        vo.aiSeverity = row.getAiSeverity();
        vo.impactScore = row.getImpactScore();
        vo.finalSeverity = row.getFinalSeverity();
        vo.referenceAssessmentId = row.getReferenceAssessmentId();
        vo.triageReason = row.getTriageReason();
        vo.occurredAt = row.getOccurredAt();
        vo.createdAt = row.getCreatedAt();
        vo.resolvedAt = row.getResolvedAt();
        vo.version = row.getVersion();
        vo.asset = new AssetBrief(row.getAssetId(), row.getAssetCode(), row.getAssetName(),
                row.getAssetCategory(), row.getAssetCriticality(), row.getAssetSlaResponseMin());
        vo.reporter = new UserBrief(row.getReporterId(), row.getReporterName());
        vo.assignee = row.getAssigneeId() == null
                ? null
                : new UserBrief(row.getAssigneeId(), row.getAssigneeName());
        return vo;
    }

    /** 关联资产摘要：仅业务必需字段，不含创建时间等内部信息。 */
    public record AssetBrief(Long id, String assetCode, String assetName, String category,
                             Integer criticality, Integer slaResponseMin) {
    }

    /** 协作者摘要：只含 ID 与显示名。 */
    public record UserBrief(Long id, String realName) {
    }

    public Long getId() {
        return id;
    }

    public String getIncidentNo() {
        return incidentNo;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getStatus() {
        return status;
    }

    public Long getAssetId() {
        return assetId;
    }

    public Long getReporterId() {
        return reporterId;
    }

    public Long getAssigneeId() {
        return assigneeId;
    }

    public String getAiSeverity() {
        return aiSeverity;
    }

    public Integer getImpactScore() {
        return impactScore;
    }

    public String getFinalSeverity() {
        return finalSeverity;
    }

    public Long getReferenceAssessmentId() {
        return referenceAssessmentId;
    }

    public String getTriageReason() {
        return triageReason;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public AssetBrief getAsset() {
        return asset;
    }

    public UserBrief getReporter() {
        return reporter;
    }

    public UserBrief getAssignee() {
        return assignee;
    }

    public PageResponse<AssessmentVO> getAssessments() {
        return assessments;
    }

    public void setAssessments(PageResponse<AssessmentVO> assessments) {
        this.assessments = assessments;
    }
}
