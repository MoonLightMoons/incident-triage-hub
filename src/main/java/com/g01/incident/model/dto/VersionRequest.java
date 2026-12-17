package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 仅带乐观锁版本号的流转入参（契约 #20 开始处置、#25 归档），可选备注。
 */
public record VersionRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @Size(max = 500, message = "备注长度不能超过 500 个字符")
        String remark
) {
    public VersionRequest {
        remark = remark == null ? null : remark.strip();
    }
}
