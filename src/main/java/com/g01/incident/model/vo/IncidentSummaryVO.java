package com.g01.incident.model.vo;

import com.g01.incident.model.entity.Incident;
import java.time.LocalDateTime;

/**
 * 工单摘要视图（契约 §4「工单摘要结构」）。所有状态流转接口成功时默认返回该对象。
 *
 * <p>同时作为列表查询的 MyBatis 映射目标：SQL 里的列别名与属性名一一对应。
 * 严禁在此扩展手机号、密码等敏感字段。
 */
public class IncidentSummaryVO {

    private Long id;
    private String incidentNo;
    private String title;
    private String status;
    private Long assetId;
    private Long reporterId;
    private Long assigneeId;
    private String aiSeverity;
    private Integer impactScore;
    private String finalSeverity;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    private Integer version;

    /** 由实体映射：所有写操作成功后统一返回最新摘要（含递增后的 version）。 */
    public static IncidentSummaryVO of(Incident incident) {
        IncidentSummaryVO vo = new IncidentSummaryVO();
        vo.id = incident.getId();
        vo.incidentNo = incident.getIncidentNo();
        vo.title = incident.getTitle();
        vo.status = incident.getStatus();
        vo.assetId = incident.getAssetId();
        vo.reporterId = incident.getReporterId();
        vo.assigneeId = incident.getAssigneeId();
        vo.aiSeverity = incident.getAiSeverity();
        vo.impactScore = incident.getImpactScore();
        vo.finalSeverity = incident.getFinalSeverity();
        vo.occurredAt = incident.getOccurredAt();
        vo.createdAt = incident.getCreatedAt();
        vo.resolvedAt = incident.getResolvedAt();
        vo.version = incident.getVersion();
        return vo;
    }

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

    public Long getReporterId() {
        return reporterId;
    }

    public void setReporterId(Long reporterId) {
        this.reporterId = reporterId;
    }

    public Long getAssigneeId() {
        return assigneeId;
    }

    public void setAssigneeId(Long assigneeId) {
        this.assigneeId = assigneeId;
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
