package com.g01.incident.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.PageResponse;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.model.dto.IncidentListQuery;
import com.g01.incident.model.vo.IncidentDetailRow;
import com.g01.incident.model.vo.IncidentDetailVO;
import com.g01.incident.model.vo.IncidentSummaryVO;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.port.AssessmentPort;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单检索与详情（成员 B 主责，契约 #16 / #17）。
 *
 * <p>三条硬约束：
 * <ol>
 *   <li><b>可见范围先于分页</b>：角色过滤条件写在 SQL 的 WHERE 里，而不是查出来再在内存里筛；</li>
 *   <li><b>详情零 N+1</b>：主字段、资产摘要、两位协作者姓名由一条 LEFT JOIN 取回；</li>
 *   <li><b>评估历史独立分页</b>：单独一条 SQL，避免与主表 JOIN 后放大行数。</li>
 * </ol>
 */
@Service
@Transactional(readOnly = true)
public class IncidentQueryService {

    private static final long DEFAULT_PAGE = 1L;
    private static final long DEFAULT_SIZE = 20L;
    private static final long MAX_SIZE = 100L;

    private final IncidentMapper incidentMapper;
    private final IncidentAccessGuard accessGuard;
    private final AssessmentPort assessmentPort;

    public IncidentQueryService(IncidentMapper incidentMapper,
                                IncidentAccessGuard accessGuard,
                                AssessmentPort assessmentPort) {
        this.incidentMapper = incidentMapper;
        this.accessGuard = accessGuard;
        this.assessmentPort = assessmentPort;
    }

    public PageResponse<IncidentSummaryVO> list(IncidentListQuery query) {
        UserContext.LoginUser me = UserContext.require();
        long page = requirePage(query.getPage());
        long size = requireSize(query.getSize());
        String status = validateStatus(query.getStatus());
        String finalSeverity = validateSeverity(query.getFinalSeverity());
        LocalDateTime createdFrom = toUtcOrNull(query.getCreatedFrom(), "createdFrom");
        LocalDateTime createdTo = toUtcOrNull(query.getCreatedTo(), "createdTo");
        validateWindow(createdFrom, createdTo);

        IPage<IncidentSummaryVO> result = incidentMapper.selectPage(
                new Page<>(page, size),
                me.role().name(),
                me.userId(),
                trimToNull(query.getIncidentNo()),
                trimToNull(query.getTitle()),
                status,
                finalSeverity,
                query.getAssetId(),
                createdFrom,
                createdTo);

        return PageResponse.of(result.getRecords(), result.getCurrent(), result.getSize(), result.getTotal());
    }

    public IncidentDetailVO detail(long id, Long assessmentPage, Long assessmentSize) {
        UserContext.LoginUser me = UserContext.require();
        long page = assessmentPage == null ? DEFAULT_PAGE : requirePage(assessmentPage);
        long size = assessmentSize == null ? DEFAULT_SIZE : requireSize(assessmentSize);

        IncidentDetailRow row = incidentMapper.selectDetail(id);
        if (row == null) {
            throw BusinessException.of(ErrorCode.RESOURCE_NOT_FOUND, "工单不存在");
        }
        accessGuard.assertViewable(row, me.role(), me.userId());

        IncidentDetailVO detail = IncidentDetailVO.from(row);
        detail.setAssessments(assessmentPort.pageOfIncident(id, page, size));
        return detail;
    }

    private long requirePage(long page) {
        if (page < 1) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "page 必须从 1 开始");
        }
        return page;
    }

    private long requireSize(long size) {
        if (size < 1 || size > MAX_SIZE) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "size 取值范围为 1–100");
        }
        return size;
    }

    private String validateStatus(String status) {
        String normalized = trimToNull(status);
        if (normalized == null) {
            return null;
        }
        try {
            return IncidentStatus.valueOf(normalized).name();
        } catch (IllegalArgumentException ex) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "未知的工单状态：" + normalized);
        }
    }

    private String validateSeverity(String severity) {
        String normalized = trimToNull(severity);
        if (normalized == null) {
            return null;
        }
        if (!normalized.matches("P[0-3]")) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "最终等级只能是 P0 / P1 / P2 / P3");
        }
        return normalized;
    }

    private void validateWindow(LocalDateTime createdFrom, LocalDateTime createdTo) {
        if ((createdFrom == null) != (createdTo == null)) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "createdFrom 与 createdTo 必须同时提供或同时省略");
        }
        if (createdFrom != null && !createdFrom.isBefore(createdTo)) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "createdFrom 必须早于 createdTo");
        }
    }

    private LocalDateTime toUtcOrNull(OffsetDateTime value, String field) {
        if (value == null) {
            return null;
        }
        try {
            return value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (RuntimeException ex) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, field + " 时间格式不合法");
        }
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
