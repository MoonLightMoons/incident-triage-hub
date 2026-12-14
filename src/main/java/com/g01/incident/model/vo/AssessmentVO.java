package com.g01.incident.model.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

/**
 * 评估记录视图（契约 §5「评估对象结构」）。成员 C 负责产出与落库，成员 B 只消费。
 *
 * <p>已落库记录额外包含 {@code id}、{@code createdAt} 与 {@code isAdopted}；
 * 上报前预评估不落库，因此不会有这三个字段的值。
 *
 * <p>字段 {@code adopted} 对应列 {@code is_adopted}，对外 JSON 名称由
 * {@link JsonProperty} 固定为 {@code isAdopted}，与契约保持一致。
 */
public class AssessmentVO {

    private Long id;
    private Long incidentId;
    private String engineType;
    private String modelName;
    private String suggestedSeverity;
    private Integer impactScore;
    private String affectedScope;
    private String rootCauseGuess;
    private String mitigationSteps;
    private Boolean adopted;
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

    @JsonProperty("isAdopted")
    public Boolean getAdopted() {
        return adopted;
    }

    public void setAdopted(Boolean adopted) {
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
