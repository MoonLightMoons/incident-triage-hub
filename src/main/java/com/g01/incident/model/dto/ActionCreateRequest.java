package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 追加应急处置记录的入参（{@code #28}，对应 ACT-01）。
 *
 * <p>注意：本接口<b>不接收</b> {@code version}。按需求，追加记录不改变工单状态与版本号，
 * 因此它不参与乐观锁竞争；并发安全性由"仅当前处理人 + 仅 IN_PROGRESS"两个前置条件保证。
 */
public class ActionCreateRequest {

    @NotNull(message = "操作类型不能为空")
    @Pattern(regexp = "DIAGNOSE|MITIGATE|REPAIR|NOTIFY",
            message = "操作类型只能是 DIAGNOSE、MITIGATE、REPAIR 或 NOTIFY")
    private String actionType;

    @NotBlank(message = "处置详情不能为空")
    @Size(max = 2000, message = "处置详情长度不能超过 2000 个字符")
    private String actionDetail;

    @Min(value = 0, message = "耗时不能为负数")
    private Integer costMinutes;

    public String getActionType() {
        return actionType;
    }

    public void setActionType(String actionType) {
        this.actionType = actionType == null ? null : actionType.strip();
    }

    public String getActionDetail() {
        return actionDetail;
    }

    public void setActionDetail(String actionDetail) {
        this.actionDetail = actionDetail == null ? null : actionDetail.strip();
    }

    public Integer getCostMinutes() {
        return costMinutes;
    }

    public void setCostMinutes(Integer costMinutes) {
        this.costMinutes = costMinutes;
    }
}
