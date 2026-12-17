package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.PageResponse;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.mapper.TimelineMapper;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.vo.TimelineEntryVO;
import com.g01.incident.security.UserContext;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单时间轴（成员 B 实现，对应 ACT-02 / {@code #29}）。
 *
 * <p>时间轴与"评估历史"是两条独立的读取路径：前者合并状态日志与处置记录，
 * 后者走工单详情的 {@code assessments} 分页（ASM 相关），二者不混在一个接口里。
 *
 * <p>归属校验与详情一致：可见范围之外的工单统一返回 {@code 40302}，
 * 不区分"不存在"与"无权访问"，避免通过错误码探测他人工单是否存在。
 */
@Service
public class TimelineService {

    private static final long DEFAULT_PAGE = 1L;
    private static final long DEFAULT_SIZE = 20L;
    private static final long MAX_SIZE = 100L;

    private final TimelineMapper timelineMapper;
    private final IncidentMapper incidentMapper;
    private final IncidentAccessGuard accessGuard;

    public TimelineService(TimelineMapper timelineMapper,
                           IncidentMapper incidentMapper,
                           IncidentAccessGuard accessGuard) {
        this.timelineMapper = timelineMapper;
        this.incidentMapper = incidentMapper;
        this.accessGuard = accessGuard;
    }

    @Transactional(readOnly = true)
    public PageResponse<TimelineEntryVO> timeline(long incidentId, Long page, Long size) {
        UserContext.LoginUser me = UserContext.require();

        Incident incident = incidentMapper.selectById(incidentId);
        if (incident == null) {
            throw BusinessException.of(ErrorCode.RESOURCE_NOT_FOUND, "工单不存在");
        }
        accessGuard.assertViewable(incident, me.role(), me.userId());

        long safePage = page == null ? DEFAULT_PAGE : page;
        long safeSize = size == null ? DEFAULT_SIZE : size;
        if (safePage < 1) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "page 必须从 1 开始");
        }
        if (safeSize < 1 || safeSize > MAX_SIZE) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "size 取值范围为 1–100");
        }

        long total = timelineMapper.countTimeline(incidentId);
        if (total == 0) {
            return PageResponse.empty(safePage, safeSize);
        }
        List<TimelineEntryVO> items = timelineMapper.selectTimeline(
                incidentId, (safePage - 1) * safeSize, safeSize);
        return PageResponse.of(items, safePage, safeSize, total);
    }
}
