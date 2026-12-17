package com.g01.incident.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 提请验证入参（契约 #21）。
 *
 * <p>三项业务文本必填：修复结论、验证方法与预期结果。服务端会在<b>同一事务</b>内
 * 写入一条 {@code REPAIR} 处置记录、更新工单状态并追加状态日志。
 */
public record SubmitVerifyRequest(

        @NotNull(message = "版本号不能为空")
        @Min(value = 0, message = "版本号不能为负数")
        Integer version,

        @NotBlank(message = "修复结论不能为空")
        @Size(max = 2000, message = "修复结论长度不能超过 2000 个字符")
        String repairSummary,

        @NotBlank(message = "验证方法不能为空")
        @Size(max = 1000, message = "验证方法长度不能超过 1000 个字符")
        String verifyMethod,

        @NotBlank(message = "预期结果不能为空")
        @Size(max = 1000, message = "预期结果长度不能超过 1000 个字符")
        String expectedResult,

        @Min(value = 0, message = "处置耗时不能为负数")
        Integer costMinutes
) {
    public SubmitVerifyRequest {
        repairSummary = repairSummary == null ? null : repairSummary.strip();
        verifyMethod = verifyMethod == null ? null : verifyMethod.strip();
        expectedResult = expectedResult == null ? null : expectedResult.strip();
    }
}
