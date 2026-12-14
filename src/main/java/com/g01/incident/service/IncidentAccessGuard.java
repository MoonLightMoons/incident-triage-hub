package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.vo.IncidentDetailRow;
import org.springframework.stereotype.Component;

/**
 * 工单数据可见性与操作权限校验（成员 B 主责）。
 *
 * <p>这是权限体系的<b>第二道防线</b>：{@code @RequireRole} 只回答“这类角色能不能调这个接口”（{@code 40301}），
 * 本类回答“这个人能不能碰这张工单”（{@code 40302}），即水平越权防护。
 *
 * <p>可见范围（《需求规格》§2）：
 * <ul>
 *   <li>管理员：全部工单；</li>
 *   <li>上报人：仅本人上报的工单；</li>
 *   <li>评估师：本人负责的工单，以及“待分诊且未被认领”的公共池工单。</li>
 * </ul>
 *
 * <p>列表查询的可见范围由 {@code IncidentMapper.xml} 在 SQL 层注入（先过滤再分页）；
 * 本类负责单条工单的详情与写入。两处口径必须一致，修改时同步调整。
 */
@Component
public class IncidentAccessGuard {

    /** 是否可见（不抛异常，便于列表组装与单元测试）。 */
    public boolean canView(IncidentStatus status, Long assigneeId, long reporterId,
                           UserRole role, long userId) {
        return switch (role) {
            case ADMIN -> true;
            case REPORTER -> reporterId == userId;
            case ANALYST -> (assigneeId != null && assigneeId == userId)
                    || IncidentStateMachine.isUnclaimedPool(status, assigneeId);
        };
    }

    /** 可见性断言：不可见时返回 {@code 40302}。 */
    public void assertViewable(IncidentStatus status, Long assigneeId, long reporterId,
                               UserRole role, long userId) {
        if (!canView(status, assigneeId, reporterId, role, userId)) {
            throw BusinessException.of(ErrorCode.DATA_FORBIDDEN, "无权访问该工单");
        }
    }

    public void assertViewable(IncidentDetailRow row, UserRole role, long userId) {
        assertViewable(IncidentStatus.valueOf(row.getStatus()), row.getAssigneeId(),
                row.getReporterId(), role, userId);
    }

    public void assertViewable(Incident incident, UserRole role, long userId) {
        assertViewable(statusOf(incident), incident.getAssigneeId(),
                incident.getReporterId(), role, userId);
    }

    /** 仅原上报人本人可执行（补充描述、撤回、复测确认）。 */
    public void assertReporterOwner(long reporterId, long userId) {
        if (reporterId != userId) {
            throw BusinessException.of(ErrorCode.DATA_FORBIDDEN, "仅该工单的原上报人可执行此操作");
        }
    }

    public void assertReporterOwner(Incident incident, long userId) {
        assertReporterOwner(incident.getReporterId(), userId);
    }

    /**
     * 评估师在“待分诊公共池”或“本人负责”时的准入判定。
     *
     * <p>若工单已被<b>其他</b>评估师认领，则不在本账号的数据范围内 → {@code 40302}（不是版本冲突）。
     */
    public void assertAnalystInScope(IncidentStatus status, Long assigneeId, long userId) {
        if (assigneeId == null) {
            if (status != IncidentStatus.PENDING_TRIAGE) {
                throw BusinessException.of(ErrorCode.DATA_FORBIDDEN, "该工单不在待分诊公共池中");
            }
            return;
        }
        if (assigneeId != userId) {
            throw BusinessException.of(ErrorCode.DATA_FORBIDDEN, "该工单已由其他评估师负责");
        }
    }

    public void assertAnalystInScope(Incident incident, long userId) {
        assertAnalystInScope(statusOf(incident), incident.getAssigneeId(), userId);
    }

    /** 必须是当前处理人本人（开始处置、提请验证）。 */
    public void assertCurrentAssignee(Long assigneeId, long userId) {
        if (assigneeId == null || assigneeId != userId) {
            throw BusinessException.of(ErrorCode.DATA_FORBIDDEN, "仅该工单的当前处理人可执行此操作");
        }
    }

    public void assertCurrentAssignee(Incident incident, long userId) {
        assertCurrentAssignee(incident.getAssigneeId(), userId);
    }

    /** 将实体上的状态字符串安全转为枚举；数据损坏时按系统错误处理，避免静默放行。 */
    public static IncidentStatus statusOf(Incident incident) {
        try {
            return IncidentStatus.valueOf(incident.getStatus());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw BusinessException.of(ErrorCode.SYSTEM_ERROR, "工单状态数据异常");
        }
    }
}
