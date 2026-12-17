package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 复测确认入参（契约 #22）。{@code passed = false} 时 {@code reason} 必填（服务层校验）。
 */
public record VerifyRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @NotNull(message = "复测结论不能为空")
        Boolean passed,

        @Size(max = 500, message = "原因长度不能超过 500 个字符")
        String reason
) {
    public VerifyRequest {
        reason = reason == null ? null : reason.strip();
    }
}
