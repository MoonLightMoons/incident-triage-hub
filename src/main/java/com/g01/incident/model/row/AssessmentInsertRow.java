package com.g01.incident.model.row;

import java.time.LocalDateTime;

/**
 * 评估记录写入行（临时实现使用：成员 C 交付后由其自己的实体替代）。
 *
 * <p>{@code id} 由数据库自增回填，见 {@code CollaborationMapper.insertAssessment}。
 */
public class AssessmentInsertRow {

    private Long id;
    private Long incidentId;
    private String engineType;
    private String modelName;
    private String suggestedSeverity;
    private Integer impactScore;
    private String affectedScope;
    private String rootCauseGuess;
    private String mitigationSteps;
    private Integer adopted;
    private Integer latencyMs;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public void setIncidentId(Long incidentId) {
        this.incidentId = incidentId;
    }

    public String getEngineType() {
        return engineType;
    }

    public void setEngineType(String engineType) {
        this.engineType = engineType;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public String getSuggestedSeverity() {
        return suggestedSeverity;
    }

    public void setSuggestedSeverity(String suggestedSeverity) {
        this.suggestedSeverity = suggestedSeverity;
    }

    public Integer getImpactScore() {
        return impactScore;
    }

    public void setImpactScore(Integer impactScore) {
        this.impactScore = impactScore;
    }

    public String getAffectedScope() {
        return affectedScope;
    }

    public void setAffectedScope(String affectedScope) {
        this.affectedScope = affectedScope;
    }

    public String getRootCauseGuess() {
        return rootCauseGuess;
    }

    public void setRootCauseGuess(String rootCauseGuess) {
        this.rootCauseGuess = rootCauseGuess;
    }

    public String getMitigationSteps() {
        return mitigationSteps;
    }

    public void setMitigationSteps(String mitigationSteps) {
        this.mitigationSteps = mitigationSteps;
    }

    public Integer getAdopted() {
        return adopted;
    }

    public void setAdopted(Integer adopted) {
        this.adopted = adopted;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
