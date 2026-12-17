package com.g01.incident.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * 正式上报入参（契约 #15）。
 *
 * <p>{@code occurredAt} 必须携带时区偏移，由服务端换算为 UTC 后与 {@code Clock} 比较；
 * 晚于服务端当前时间的故障发生时间一律拒绝（{@code 40001}）。
 * 文本字段在服务层统一 {@code strip()} 后再校验与落库。
 */
public record IncidentCreateRequest(

        @NotBlank(message = "标题不能为空")
        @Size(max = 120, message = "标题长度不能超过 120 个字符")
        String title,

        @NotBlank(message = "故障描述不能为空")
        @Size(max = 4000, message = "故障描述长度不能超过 4000 个字符")
        String description,

        @NotNull(message = "资产 ID 不能为空")
        @Positive(message = "资产 ID 必须为正整数")
        Long assetId,

        @NotNull(message = "故障发生时间不能为空")
        OffsetDateTime occurredAt
) {
    /** 先去除首尾空白再交给 Bean Validation，避免"刚好达到长度上限 + 多余空格"被误判。 */
    public IncidentCreateRequest {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
    }
}
