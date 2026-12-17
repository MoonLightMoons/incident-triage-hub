package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.g01.incident.model.dto.ActionCreateRequest;
import com.g01.incident.model.dto.IncidentCreateRequest;
import com.g01.incident.model.dto.IncidentUpdateRequest;
import com.g01.incident.model.dto.ReasonRequest;
import com.g01.incident.model.dto.SubmitVerifyRequest;
import com.g01.incident.model.dto.TriageRequest;
import com.g01.incident.model.dto.VersionRequest;
import com.g01.incident.model.dto.VerifyRequest;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 入参文本先去空白再校验（评审意见：先校验后 trim 会把"恰好达到长度上限 + 多余空格"误判）。
 *
 * <p>做法是在 record 的紧凑构造器 / 类 setter 里直接 strip，Bean Validation 看到的已是清理后的值。
 */
class DtoTrimTest {

    @Test
    @DisplayName("上报入参：标题与描述去除首尾空白")
    void incidentCreateTrims() {
        IncidentCreateRequest req = new IncidentCreateRequest(
                "  统一认证无法登录  ", "\n 故障描述 \t ", 1L, OffsetDateTime.parse("2026-01-01T00:00:00Z"));
        assertEquals("统一认证无法登录", req.title());
        assertEquals("故障描述", req.description());
    }

    @Test
    @DisplayName("补充描述入参去除首尾空白")
    void incidentUpdateTrims() {
        assertEquals("新描述", new IncidentUpdateRequest(1, "  新描述  ").description());
    }

    @Test
    @DisplayName("提请验证的三个文本字段均去除首尾空白")
    void submitVerifyTrims() {
        SubmitVerifyRequest req = new SubmitVerifyRequest(2, "  修复结论 ", " 验证方法 ", " 预期结果  ", 5);
        assertEquals("修复结论", req.repairSummary());
        assertEquals("验证方法", req.verifyMethod());
        assertEquals("预期结果", req.expectedResult());
    }

    @Test
    @DisplayName("驳回/撤回原因、复测原因、备注、定级理由均去除首尾空白")
    void otherTextFieldsTrim() {
        assertEquals("重复报障", new ReasonRequest(0, " 重复报障 ").reason());
        assertEquals("仍不可用", new VerifyRequest(3, false, " 仍不可用 ").reason());
        assertEquals("已复盘", new VersionRequest(4, " 已复盘 ").remark());
        TriageRequest triage = new TriageRequest(0, " P2 ", null, " 影响面有限 ");
        assertEquals("P2", triage.finalSeverity());
        assertEquals("影响面有限", triage.triageReason());
    }

    @Test
    @DisplayName("处置记录入参：类型与详情的 setter 会去除首尾空白")
    void actionRequestTrims() {
        ActionCreateRequest req = new ActionCreateRequest();
        req.setActionType(" DIAGNOSE ");
        req.setActionDetail("  排查日志  ");
        assertEquals("DIAGNOSE", req.getActionType());
        assertEquals("排查日志", req.getActionDetail());
    }

    @Test
    @DisplayName("null 保持为 null，不产生空字符串")
    void nullStaysNull() {
        assertNull(new IncidentUpdateRequest(1, null).description());
        assertNull(new ReasonRequest(0, null).reason());
        ActionCreateRequest req = new ActionCreateRequest();
        req.setActionDetail(null);
        assertNull(req.getActionDetail());
    }
}
