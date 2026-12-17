package com.g01.incident.model.vo;

import java.time.LocalDateTime;

/**
 * 处置记录视图（{@code POST /api/incidents/{id}/actions} 的响应体）。
 *
 * <p>字段与《API 契约》§5「时间轴条目结构」中 {@code ACTION} 条目的额外字段保持一致，
 * 便于前端把"刚追加的记录"直接插进时间轴而不用重新拉取。
 */
public class ActionVO {

    private Long id;
    private Long incidentId;
    private Long operatorId;
    private String operatorName;
    private String actionType;
    private String actionDetail;
    private Integer costMinutes;
    private String verifyMethod;
    private String expectedResult;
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

    public Long getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(Long operatorId) {
        this.operatorId = operatorId;
    }

    public String getOperatorName() {
        return operatorName;
    }

    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
    }

    public String getActionType() {
        return actionType;
    }

    public void setActionType(String actionType) {
        this.actionType = actionType;
    }

    public String getActionDetail() {
        return actionDetail;
    }

    public void setActionDetail(String actionDetail) {
        this.actionDetail = actionDetail;
    }

    public Integer getCostMinutes() {
        return costMinutes;
    }

    public void setCostMinutes(Integer costMinutes) {
        this.costMinutes = costMinutes;
    }

    public String getVerifyMethod() {
        return verifyMethod;
    }

    public void setVerifyMethod(String verifyMethod) {
        this.verifyMethod = verifyMethod;
    }

    public String getExpectedResult() {
        return expectedResult;
    }

    public void setExpectedResult(String expectedResult) {
        this.expectedResult = expectedResult;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
