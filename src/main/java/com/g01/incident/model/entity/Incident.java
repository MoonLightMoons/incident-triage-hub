package com.g01.incident.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/**
 * 工单主表 {@code biz_incident} 实体（成员 B 主责）。
 *
 * <p>约定：
 * <ul>
 *   <li>{@code status} 以 {@link com.g01.incident.common.enums.IncidentStatus} 的名称存储；
 *       实体内保留字符串形态，避免 MyBatis 枚举类型处理器在不同版本上的隐式差异。</li>
 *   <li>{@code version} 为乐观锁版本号，建单为 {@code 0}，每次成功修改描述或推进状态后加 1。
 *       注意：本实体<b>不</b>使用 MyBatis-Plus 的 {@code @Version}——状态流转需要把
 *       {@code status} / {@code assignee_id} 一并放进 WHERE 条件，统一由
 *       {@code IncidentMapper.xml} 手写条件更新，避免两套自增逻辑叠加。</li>
 *   <li>所有时间列按 UTC 语义存放，精确到微秒。</li>
 * </ul>
 */
@TableName("biz_incident")
public class Incident {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String incidentNo;

    private String title;

    private String description;

    private Long assetId;

    private Long reporterId;

    private Long assigneeId;

    /** 定级快照：被引用评估记录的建议等级（建单时为首次评估的建议等级）。 */
    private String aiSeverity;

    /** 定级快照：被引用评估记录的影响分（0–100）。 */
    private Integer impactScore;

    private String finalSeverity;

    private Long referenceAssessmentId;

    private String triageReason;

    private String status;

    private String dedupKey;

    private Integer version;

    private LocalDateTime occurredAt;

    private LocalDateTime createdAt;

    private LocalDateTime resolvedAt;

    private LocalDateTime updatedAt;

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDedupKey() {
        return dedupKey;
    }

    public void setDedupKey(String dedupKey) {
        this.dedupKey = dedupKey;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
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

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
