package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 补充描述入参（契约 #18）。仅原上报人、且工单仍处于 {@code PENDING_TRIAGE} 时可用。
 */
public record IncidentUpdateRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @NotBlank(message = "故障描述不能为空")
        @Size(max = 4000, message = "故障描述长度不能超过 4000 个字符")
        String description
) {
    public IncidentUpdateRequest {
        description = description == null ? null : description.strip();
    }
}
