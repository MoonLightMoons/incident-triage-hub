package com.g01.incident.model.vo;

import java.time.LocalDateTime;

/**
 * 时间轴条目（{@code GET /api/incidents/{id}/timeline}，对应 ACT-02）。
 *
 * <p>状态变更与应急处置合并到同一视图，用 {@code entryType} 区分：
 * {@code STATUS} 条目带 {@code fromStatus / toStatus / remark}，
 * {@code ACTION} 条目带 {@code actionType / actionDetail / costMinutes}，
 * 由"提请验证"生成的记录还带 {@code verifyMethod / expectedResult}。
 *
 * <p><b>前端注意：</b>两张底层表的自增主键可能重复，列表渲染必须以
 * {@code entryType + id} 作为联合唯一键（API 契约 §5 明确要求）。
 */
public class TimelineEntryVO {

    private Long id;
    private String entryType;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;

    /** STATUS 专用。 */
    private String fromStatus;
    private String toStatus;
    private String remark;

    /** ACTION 专用。 */
    private String actionType;
    private String actionDetail;
    private Integer costMinutes;
    private String verifyMethod;
    private String expectedResult;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEntryType() {
        return entryType;
    }

    public void setEntryType(String entryType) {
        this.entryType = entryType;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(String fromStatus) {
        this.fromStatus = fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public void setToStatus(String toStatus) {
        this.toStatus = toStatus;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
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
}
