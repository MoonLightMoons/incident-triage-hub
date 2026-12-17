package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.mapper.IncidentStatusLogMapper;
import com.g01.incident.model.dto.IncidentCreateRequest;
import com.g01.incident.model.dto.IncidentUpdateRequest;
import com.g01.incident.model.dto.ReasonRequest;
import com.g01.incident.model.dto.SubmitVerifyRequest;
import com.g01.incident.model.dto.TriageRequest;
import com.g01.incident.model.dto.VerifyRequest;
import com.g01.incident.model.dto.VersionRequest;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.entity.IncidentStatusLog;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.model.vo.IncidentCreateResultVO;
import com.g01.incident.model.vo.IncidentSummaryVO;
import com.g01.incident.model.vo.TriageResultVO;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import com.g01.incident.service.port.ActionPort;
import com.g01.incident.service.port.AssessmentPort;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单写操作编排（成员 B 主责，契约 #15、#18–#25）。
 *
 * <p>统一流程（《系统设计方案》§4）：
 * <pre>
 * 读取工单 → 角色/归属校验(40302) → 状态机校验(40901) → 条件更新(WHERE status + version)
 *          → 受影响行数为 0 ? 用 FOR UPDATE 当前读判定 40901 / 40903
 *          → 追加状态日志（与业务写入同事务）
 * </pre>
 *
 * <p>所有写方法都标注 {@code @Transactional(rollbackFor = Exception.class)}：
 * 业务写入与状态日志必须“同生共死”，任何一步异常都完整回滚（QA-18）。
 * 失败请求绝不写入任何日志行（QA-15）。
 */
@Service
public class IncidentCommandService {

    private final IncidentMapper incidentMapper;
    private final IncidentStatusLogMapper statusLogMapper;
    private final IncidentAccessGuard accessGuard;
    private final AssessmentPort assessmentPort;
    private final PreviewAssessmentCache previewCache;
    private final ActionPort actionPort;
    private final IncidentRegistrationTx registrationTx;
    private final Clock clock;

    public IncidentCommandService(IncidentMapper incidentMapper,
                                  IncidentStatusLogMapper statusLogMapper,
                                  IncidentAccessGuard accessGuard,
                                  AssessmentPort assessmentPort,
                                  PreviewAssessmentCache previewCache,
                                  ActionPort actionPort,
                                  IncidentRegistrationTx registrationTx,
                                  Clock clock) {
        this.incidentMapper = incidentMapper;
        this.statusLogMapper = statusLogMapper;
        this.accessGuard = accessGuard;
        this.assessmentPort = assessmentPort;
        this.previewCache = previewCache;
        this.actionPort = actionPort;
        this.registrationTx = registrationTx;
        this.clock = clock;
    }

    /**
     * #15 正式上报。
     *
     * <p><b>不加事务</b>：评估在事务外完成，落库交给 {@link IncidentRegistrationTx}。
     * 防重摘要用“请求进入时”的 UTC 自然分钟计算，与事务内的时间戳解耦。
     */
    public IncidentCreateResultVO create(IncidentCreateRequest request) {
        UserContext.LoginUser me = UserContext.require();
        LocalDateTime occurredAt = toUtc(request.occurredAt());
        if (occurredAt.isAfter(LocalDateTime.now(clock))) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "故障发生时间不能晚于当前时间");
        }
        String title = requireText(request.title(), "标题");
        String description = requireText(request.description(), "故障描述");

        String dedupKey = DedupKeyFactory.of(me.userId(), request.assetId(), title, clock.instant());
        AssessmentPort.AssessmentOutcome outcome = previewCache
                .consume(me.userId(), request.assetId(), title, description)
                .orElseGet(() -> assessmentPort.evaluate(request.assetId(), title, description));

        IncidentRegistrationTx.Outcome registered = registrationTx.register(
                new IncidentRegistrationTx.Command(me.userId(), request.assetId(), title, description,
                        occurredAt, dedupKey, outcome));
        return IncidentCreateResultVO.of(registered.incident(), registered.assessment());
    }

    /** #18 补充描述：状态不变、版本号 +1，已有评估记录与状态日志保持原样。 */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO updateDescription(long id, IncidentUpdateRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertViewable(incident, me.role(), me.userId());
        accessGuard.assertReporterOwner(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        if (from != IncidentStatus.PENDING_TRIAGE) {
            throw BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单当前状态为 " + from + "，只有待分诊工单可以补充描述");
        }
        String description = requireText(request.description(), "故障描述");
        int rows = incidentMapper.updateDescription(id, me.userId(), request.version(), description,
                LocalDateTime.now(clock));
        if (rows == 0) {
            throw conflict(id, from, from, request.version());
        }
        return summaryOf(id);
    }

    /** #19 认领并定级：锁定最终等级与定级快照，并在同事务内回写评估采纳标记。 */
    @Transactional(rollbackFor = Exception.class)
    public TriageResultVO triage(long id, TriageRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertAnalystInScope(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.TRIAGED);

        AssessmentVO reference = request.assessmentId() != null
                ? assessmentPort.findById(request.assessmentId())
                : assessmentPort.findFirstOfIncident(id);
        if (reference == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID,
                    "该工单尚无可用评估记录，请先触发一次复评后再认领");
        }
        if (reference.getIncidentId() == null || reference.getIncidentId() != id) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "参考评估记录不属于该工单");
        }

        String finalSeverity = request.finalSeverity();
        String triageReason = trimToNull(request.triageReason());
        boolean consistent = finalSeverity.equals(reference.getSuggestedSeverity());
        if (!consistent && triageReason == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID,
                    "人工定级与参考评估的建议等级不一致时必须填写定级理由");
        }

        int rows = incidentMapper.triage(id, request.version(), me.userId(), finalSeverity,
                reference.getId(), triageReason, reference.getSuggestedSeverity(),
                reference.getImpactScore(), LocalDateTime.now(clock));
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.TRIAGED, request.version());
        }
        if (consistent) {
            assessmentPort.markAdopted(reference.getId());
        }
        appendLog(id, from, IncidentStatus.TRIAGED, me.userId(), triageReason, LocalDateTime.now(clock));
        // #19 需返回定级快照（含被引用的评估 ID 与改级理由），普通摘要不含这两项
        return TriageResultVO.of(requireIncident(id));
    }

    /** #20 开始处置。 */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO start(long id, VersionRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertCurrentAssignee(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        // "开始处置"只能从 TRIAGED 发起。仅用 assertCanTransit 不够：
        // PENDING_VERIFY → IN_PROGRESS 是"复测打回"的合法边，会让待验证工单误入本接口。
        if (from != IncidentStatus.TRIAGED) {
            throw BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单当前状态为 " + from + "，只有待处置（TRIAGED）的工单可以开始处置");
        }
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.IN_PROGRESS);

        LocalDateTime now = LocalDateTime.now(clock);
        int rows = incidentMapper.start(id, me.userId(), request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.IN_PROGRESS, request.version());
        }
        appendLog(id, from, IncidentStatus.IN_PROGRESS, me.userId(), trimToNull(request.remark()), now);
        return summaryOf(id);
    }

    /**
     * #21 提请验证：状态更新、REPAIR 处置记录、状态日志三者同一事务。
     * 先做条件更新：失败即抛出，处置记录根本不会写入，避免孤立记录。
     */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO submitVerify(long id, SubmitVerifyRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertCurrentAssignee(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.PENDING_VERIFY);

        LocalDateTime now = LocalDateTime.now(clock);
        int rows = incidentMapper.submitVerify(id, me.userId(), request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.PENDING_VERIFY, request.version());
        }
        actionPort.recordRepair(id, me.userId(),
                requireText(request.repairSummary(), "修复结论"),
                requireText(request.verifyMethod(), "验证方法"),
                requireText(request.expectedResult(), "预期结果"),
                request.costMinutes(), now);
        appendLog(id, from, IncidentStatus.PENDING_VERIFY, me.userId(), null, now);
        return summaryOf(id);
    }

    /**
     * #22 复测确认：通过则写入 {@code resolved_at} 并进入 {@code RESOLVED}；
     * 未通过必须填写原因，退回 {@code IN_PROGRESS} 且 {@code resolved_at} 保持为空。
     */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO verify(long id, VerifyRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertViewable(incident, me.role(), me.userId());
        accessGuard.assertReporterOwner(incident, me.userId());

        boolean passed = Boolean.TRUE.equals(request.passed());
        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStatus target = passed ? IncidentStatus.RESOLVED : IncidentStatus.IN_PROGRESS;
        // 复测只能从 PENDING_VERIFY 发起；同理避免 IN_PROGRESS → IN_PROGRESS 这类自环走进冲突归因
        if (from != IncidentStatus.PENDING_VERIFY) {
            throw BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单当前状态为 " + from + "，只有待验证（PENDING_VERIFY）的工单可以提交复测结论");
        }
        IncidentStateMachine.assertCanTransit(from, target);

        String reason = trimToNull(request.reason());
        if (!passed && reason == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "验证未通过时必须填写原因");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        int rows = passed
                ? incidentMapper.verifyPass(id, me.userId(), request.version(), now)
                : incidentMapper.verifyReject(id, me.userId(), request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, target, request.version());
        }
        appendLog(id, from, target, me.userId(), reason, now);
        return summaryOf(id);
    }

    /** #23 驳回：评估师对未认领的待分诊工单执行，进入异常终态 {@code REJECTED}。 */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO reject(long id, ReasonRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertAnalystInScope(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.REJECTED);

        String reason = requireText(request.reason(), "驳回原因");
        LocalDateTime now = LocalDateTime.now(clock);
        int rows = incidentMapper.reject(id, request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.REJECTED, request.version());
        }
        appendLog(id, from, IncidentStatus.REJECTED, me.userId(), reason, now);
        return summaryOf(id);
    }

    /** #24 撤回：原上报人对未认领的待分诊工单执行，进入异常终态 {@code CANCELLED}。 */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO cancel(long id, ReasonRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);
        accessGuard.assertViewable(incident, me.role(), me.userId());
        accessGuard.assertReporterOwner(incident, me.userId());

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.CANCELLED);

        String reason = requireText(request.reason(), "撤回原因");
        LocalDateTime now = LocalDateTime.now(clock);
        int rows = incidentMapper.cancel(id, me.userId(), request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.CANCELLED, request.version());
        }
        appendLog(id, from, IncidentStatus.CANCELLED, me.userId(), reason, now);
        return summaryOf(id);
    }

    /** #25 归档：管理员对 {@code RESOLVED} 工单执行，不修改 {@code resolved_at}。 */
    @Transactional(rollbackFor = Exception.class)
    public IncidentSummaryVO close(long id, VersionRequest request) {
        UserContext.LoginUser me = UserContext.require();
        Incident incident = requireIncident(id);

        IncidentStatus from = IncidentAccessGuard.statusOf(incident);
        IncidentStateMachine.assertCanTransit(from, IncidentStatus.CLOSED);

        LocalDateTime now = LocalDateTime.now(clock);
        int rows = incidentMapper.close(id, request.version(), now);
        if (rows == 0) {
            throw conflict(id, from, IncidentStatus.CLOSED, request.version());
        }
        appendLog(id, from, IncidentStatus.CLOSED, me.userId(), trimToNull(request.remark()), now);
        return summaryOf(id);
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private Incident requireIncident(long id) {
        Incident incident = incidentMapper.selectById(id);
        if (incident == null) {
            throw BusinessException.of(ErrorCode.RESOURCE_NOT_FOUND, "工单不存在");
        }
        return incident;
    }

    private IncidentSummaryVO summaryOf(long id) {
        return IncidentSummaryVO.of(requireIncident(id));
    }

    private void appendLog(long incidentId, IncidentStatus from, IncidentStatus to, long operatorId,
                           String remark, LocalDateTime now) {
        IncidentStatusLog entry = new IncidentStatusLog();
        entry.setIncidentId(incidentId);
        entry.setFromStatus(from == null ? null : from.name());
        entry.setToStatus(to.name());
        entry.setOperatorId(operatorId);
        entry.setRemark(remark);
        entry.setCreatedAt(now);
        statusLogMapper.insert(entry);
    }

    /**
     * 条件更新未命中时的冲突归因。
     *
     * <p>必须用 {@code SELECT ... FOR UPDATE} 做<b>当前读</b>：RR 隔离级别下普通 SELECT
     * 读到的仍是本事务开始时的快照，会把“状态已流转”误判成“版本过期”，
     * 从而返回错误的 40903 而不是 40901（QA-15 / QA-17 都检查这一点）。
     */
    private BusinessException conflict(long id, IncidentStatus expectedFrom, IncidentStatus target,
                                       int expectedVersion) {
        Incident latest = incidentMapper.selectForUpdate(id);
        if (latest == null) {
            return BusinessException.of(ErrorCode.RESOURCE_NOT_FOUND, "工单不存在");
        }
        IncidentStatus current = IncidentAccessGuard.statusOf(latest);

        // 第一优先：本次流转的目标状态已经达成，说明同一操作被他人抢先完成。
        // 典型场景是两名评估师基于同一版本并发认领，失利方按验收 QA-17 必须拿到 40903，
        // 而不能因为“状态已不是 PENDING_TRIAGE”被判成 40901。
        if (target != expectedFrom && current == target) {
            String message = target == IncidentStatus.TRIAGED
                    ? "该工单已被其他评估师认领，请刷新待分诊列表"
                    : "该工单已由其他操作者流转至 " + current + "，请刷新后重试";
            return BusinessException.of(ErrorCode.VERSION_CONFLICT, message);
        }
        if (current != expectedFrom) {
            return BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单已由 " + expectedFrom + " 流转至 " + current + "，请刷新后重试");
        }
        // 只有"认领"才存在抢占语义；其他流转的处理人本来就非空，
        // 若不加 target 判断，会把状态不符误报成"已被他人认领"（见验收 QA 的跳步场景）。
        if (target == IncidentStatus.TRIAGED && latest.getAssigneeId() != null) {
            return BusinessException.of(ErrorCode.VERSION_CONFLICT,
                    "该工单已被其他评估师认领，请刷新待分诊列表");
        }
        if (latest.getVersion() != null && latest.getVersion() != expectedVersion) {
            return BusinessException.of(ErrorCode.VERSION_CONFLICT, "数据版本已过期，请刷新后重试");
        }
        return BusinessException.of(ErrorCode.VERSION_CONFLICT, "操作未能生效，请刷新后重试");
    }

    private static LocalDateTime toUtc(OffsetDateTime value) {
        return value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static String requireText(String value, String field) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, field + "不能为空或仅由空白字符组成");
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
