package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 认领并定级入参（契约 #19）。
 *
 * <p>{@code assessmentId} 可选：未指定时默认引用该工单的首次评估；
 * 指定时必须是<b>本工单</b>已有的评估记录，否则 {@code 40001}。
 * 当人工等级与所引用评估的建议等级不一致时，{@code triageReason} 必填。
 */
public record TriageRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @NotNull(message = "最终等级不能为空")
        @Pattern(regexp = "P[0-3]", message = "最终等级只能是 P0 / P1 / P2 / P3")
        String finalSeverity,

        @Positive(message = "参考评估 ID 必须为正整数")
        Long assessmentId,

        @Size(max = 500, message = "定级理由长度不能超过 500 个字符")
        String triageReason
) {
    public TriageRequest {
        finalSeverity = finalSeverity == null ? null : finalSeverity.strip();
        triageReason = triageReason == null ? null : triageReason.strip();
    }
}
