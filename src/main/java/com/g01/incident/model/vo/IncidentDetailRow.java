package com.g01.incident.model.vo;

import java.time.LocalDateTime;

/**
 * 详情查询的扁平行对象：一条 {@code LEFT JOIN} SQL 带出工单主字段、资产摘要与两位协作者姓名。
 *
 * <p>存在的意义是“一次查询、零 N+1”：详情接口不允许先查工单再逐行回表取资产名与用户名。
 * 由 {@link IncidentDetailVO#from(IncidentDetailRow)} 组装成对外视图。
 */
public class IncidentDetailRow {

    private Long id;
    private String incidentNo;
    private String title;
    private String description;
    private String status;
    private Long assetId;
    private String assetCode;
    private String assetName;
    private String assetCategory;
    private Integer assetCriticality;
    private Integer assetSlaResponseMin;
    private Long reporterId;
    private String reporterName;
    private Long assigneeId;
    private String assigneeName;
    private String aiSeverity;
    private Integer impactScore;
    private String finalSeverity;
    private Long referenceAssessmentId;
    private String triageReason;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    private Integer version;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getIncidentNo() {
        return incidentNo;
    }

    public void setIncidentNo(String incidentNo) {
        this.incidentNo = incidentNo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getAssetId() {
        return assetId;
    }

    public void setAssetId(Long assetId) {
        this.assetId = assetId;
    }

    public String getAssetCode() {
        return assetCode;
    }

    public void setAssetCode(String assetCode) {
        this.assetCode = assetCode;
    }

    public String getAssetName() {
        return assetName;
    }

    public void setAssetName(String assetName) {
        this.assetName = assetName;
    }

    public String getAssetCategory() {
        return assetCategory;
    }

    public void setAssetCategory(String assetCategory) {
        this.assetCategory = assetCategory;
    }

    public Integer getAssetCriticality() {
        return assetCriticality;
    }

    public void setAssetCriticality(Integer assetCriticality) {
        this.assetCriticality = assetCriticality;
    }

    public Integer getAssetSlaResponseMin() {
        return assetSlaResponseMin;
    }

    public void setAssetSlaResponseMin(Integer assetSlaResponseMin) {
        this.assetSlaResponseMin = assetSlaResponseMin;
    }

    public Long getReporterId() {
        return reporterId;
    }

    public void setReporterId(Long reporterId) {
        this.reporterId = reporterId;
    }

    public String getReporterName() {
        return reporterName;
    }

    public void setReporterName(String reporterName) {
        this.reporterName = reporterName;
    }

    public Long getAssigneeId() {
        return assigneeId;
    }

    public void setAssigneeId(Long assigneeId) {
        this.assigneeId = assigneeId;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public void setAssigneeName(String assigneeName) {
        this.assigneeName = assigneeName;
    }

    public String getAiSeverity() {
        return aiSeverity;
    }

    public void setAiSeverity(String aiSeverity) {
        this.aiSeverity = aiSeverity;
    }

    public Integer getImpactScore() {
        return impactScore;
    }

    public void setImpactScore(Integer impactScore) {
        this.impactScore = impactScore;
    }

    public String getFinalSeverity() {
        return finalSeverity;
    }

    public void setFinalSeverity(String finalSeverity) {
        this.finalSeverity = finalSeverity;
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

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(LocalDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
