package com.g01.incident.model.row;

import java.time.LocalDateTime;

/**
 * 处置记录写入行（临时实现使用：成员 C 交付后由其自己的实体替代）。
 */
public class ActionInsertRow {

    private Long id;
    private Long incidentId;
    private Long operatorId;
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
