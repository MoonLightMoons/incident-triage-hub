package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.model.dto.ActionCreateRequest;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.row.ActionInsertRow;
import com.g01.incident.model.vo.ActionVO;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.port.ActionPort;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应急处置记录（成员 B 实现，对应 ACT-01）。
 *
 * <p>两条写入路径：
 * <ul>
 *   <li><b>提请验证</b>：{@link #recordRepair} 由工单主线在写事务内调用，
 *       与状态更新、状态日志原子提交（QA-18 依赖此行为）；</li>
 *   <li><b>日常追加</b>：{@link #append} 对应 {@code #28}，
 *       只允许当前处理人对 {@code IN_PROGRESS} 工单执行，<b>不改变状态与版本号</b>。</li>
 * </ul>
 *
 * <p>为什么追加记录不参与乐观锁：ACT-01 明确要求"不改变工单状态与版本号"。
 * 若也要求 version，多个处置记录并发追加时会互相顶掉，反而降低可用性；
 * 安全性改由"仅当前处理人 + 仅 IN_PROGRESS"这两个前置条件保证。
 */
@Service
public class ActionService implements ActionPort {

    private final CollaborationMapper collaborationMapper;
    private final IncidentMapper incidentMapper;
    private final IncidentAccessGuard accessGuard;
    private final Clock clock;

    public ActionService(CollaborationMapper collaborationMapper,
                         IncidentMapper incidentMapper,
                         IncidentAccessGuard accessGuard,
                         Clock clock) {
        this.collaborationMapper = collaborationMapper;
        this.incidentMapper = incidentMapper;
        this.accessGuard = accessGuard;
        this.clock = clock;
    }

    /** #28 追加应急处置记录。 */
    @Transactional(rollbackFor = Exception.class)
    public ActionVO append(long incidentId, ActionCreateRequest request) {
        UserContext.LoginUser me = UserContext.require();
        // 与"提请验证"互斥：必须在事务内用当前读锁定工单行，拿到最新状态后再校验归属与状态。
        // 若用普通 selectById，读到的仍是事务开始时的快照，可能出现
        // "工单已进入 PENDING_VERIFY，却仍成功追加处置记录"的并发脏写。
        Incident incident = incidentMapper.selectForUpdate(incidentId);
        if (incident == null) {
            throw BusinessException.of(ErrorCode.RESOURCE_NOT_FOUND, "工单不存在");
        }
        accessGuard.assertViewable(incident, me.role(), me.userId());
        accessGuard.assertCurrentAssignee(incident, me.userId());

        IncidentStatus status = IncidentAccessGuard.statusOf(incident);
        if (status != IncidentStatus.IN_PROGRESS) {
            throw BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单当前状态为 " + status + "，只有处置中的工单可以追加处置记录");
        }

        long id = insert(incidentId, me.userId(), request.getActionType(),
                stripToNull(request.getActionDetail()), request.getCostMinutes(), null, null,
                LocalDateTime.now(clock));
        return collaborationMapper.selectActionById(id);
    }

    /** 提请验证时同事务写入的修复记录。 */
    @Override
    public long recordRepair(long incidentId, long operatorId, String repairSummary,
                             String verifyMethod, String expectedResult,
                             Integer costMinutes, LocalDateTime now) {
        return insert(incidentId, operatorId, "REPAIR", repairSummary, costMinutes,
                verifyMethod, expectedResult, now);
    }

    private long insert(long incidentId, long operatorId, String actionType, String actionDetail,
                        Integer costMinutes, String verifyMethod, String expectedResult,
                        LocalDateTime now) {
        ActionInsertRow row = new ActionInsertRow();
        row.setIncidentId(incidentId);
        row.setOperatorId(operatorId);
        row.setActionType(actionType);
        row.setActionDetail(actionDetail);
        row.setCostMinutes(costMinutes);
        row.setVerifyMethod(verifyMethod);
        row.setExpectedResult(expectedResult);
        row.setCreatedAt(now);
        collaborationMapper.insertAction(row);
        return row.getId();
    }

    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
