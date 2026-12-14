package com.g01.incident.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/**
 * 状态变更日志 {@code biz_incident_status_log}（成员 B 主责）。
 *
 * <p>每次合法状态流转都必须在<b>同一数据库事务</b>内写入一条记录；
 * 建单初始日志的 {@code fromStatus} 为 {@code null}，用于还原
 * {@code PENDING_TRIAGE → TRIAGED → … → CLOSED} 的完整轨迹（主线共 6 条）。
 */
@TableName("biz_incident_status_log")
public class IncidentStatusLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long incidentId;

    /** 建单首条为 null。 */
    private String fromStatus;

    private String toStatus;

    private Long operatorId;

    private String remark;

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

    public Long getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(Long operatorId) {
        this.operatorId = operatorId;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
