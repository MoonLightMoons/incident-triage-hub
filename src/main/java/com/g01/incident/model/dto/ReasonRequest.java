package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 需填写原因的单步流转入参（契约 #23 驳回、#24 撤回）。
 *
 * <p>原因会写入状态变更日志的 {@code remark}，供原上报人与管理员在时间轴中回溯。
 */
public record ReasonRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @NotBlank(message = "原因不能为空")
        @Size(max = 500, message = "原因长度不能超过 500 个字符")
        String reason
) {
    public ReasonRequest {
        reason = reason == null ? null : reason.strip();
    }
}
