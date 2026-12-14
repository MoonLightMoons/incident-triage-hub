package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.mapper.IncidentStatusLogMapper;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.entity.IncidentStatusLog;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.service.port.AssessmentPort;
import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 正式上报的<b>写事务</b>（成员 B 主责，契约 #15）。
 *
 * <p>单独成 Bean 的原因：评估必须发生在事务之外（可能是一次外部 HTTP 调用），
 * 而落库必须原子完成。若把两者写在同一个 {@code @Transactional} 方法里，
 * 类内自调用不会经过代理，事务将静默失效——这是本项目最容易踩的坑，故拆分。
 *
 * <p>事务内顺序（《系统设计方案》§4）：
 * <ol>
 *   <li>对资产加共享锁并重查启用状态，防止“上报途中资产被停用”；</li>
 *   <li>插入工单主记录（{@code version = 0}、{@code PENDING_TRIAGE}、定级快照取自首次评估）；</li>
 *   <li>插入首次评估记录；</li>
 *   <li>插入 {@code NULL → PENDING_TRIAGE} 初始状态日志。</li>
 * </ol>
 * 任一步失败整体回滚，数据库中不会残留孤立工单或孤立评估（验收 QA-18）。
 */
@Service
public class IncidentRegistrationTx {

    private static final Logger log = LoggerFactory.getLogger(IncidentRegistrationTx.class);

    /** 工单号随机段碰撞时的有限次重试上限。 */
    private static final int MAX_INCIDENT_NO_ATTEMPTS = 5;
    private static final String DEDUP_CONSTRAINT = "uk_biz_incident_dedup";
    private static final String INCIDENT_NO_CONSTRAINT = "uk_biz_incident_no";

    private final IncidentMapper incidentMapper;
    private final IncidentStatusLogMapper statusLogMapper;
    private final CollaborationMapper collaborationMapper;
    private final AssessmentPort assessmentPort;
    private final IncidentNoGenerator incidentNoGenerator;
    private final Clock clock;

    public IncidentRegistrationTx(IncidentMapper incidentMapper,
                                  IncidentStatusLogMapper statusLogMapper,
                                  CollaborationMapper collaborationMapper,
                                  AssessmentPort assessmentPort,
                                  IncidentNoGenerator incidentNoGenerator,
                                  Clock clock) {
        this.incidentMapper = incidentMapper;
        this.statusLogMapper = statusLogMapper;
        this.collaborationMapper = collaborationMapper;
        this.assessmentPort = assessmentPort;
        this.incidentNoGenerator = incidentNoGenerator;
        this.clock = clock;
    }

    /** 上报命令：评估结果由调用方在事务外算好再传入。 */
    public record Command(long reporterId,
                          long assetId,
                          String title,
                          String description,
                          LocalDateTime occurredAt,
                          String dedupKey,
                          AssessmentPort.AssessmentOutcome outcome) {
    }

    /** 事务产物：已回填主键的工单实体与已落库的首次评估。 */
    public record Outcome(Incident incident, AssessmentVO assessment) {
    }

    @Transactional(rollbackFor = Exception.class)
    public Outcome register(Command command) {
        LocalDateTime now = LocalDateTime.now(clock);

        AssetRow asset = collaborationMapper.selectAssetForShare(command.assetId());
        if (asset == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产不存在");
        }
        if (asset.getStatus() == null || asset.getStatus() != 1) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产已停用，无法上报");
        }

        Incident incident = new Incident();
        incident.setIncidentNo(incidentNoGenerator.next());
        incident.setTitle(command.title());
        incident.setDescription(command.description());
        incident.setAssetId(command.assetId());
        incident.setReporterId(command.reporterId());
        incident.setAiSeverity(command.outcome().suggestedSeverity());
        incident.setImpactScore(command.outcome().impactScore());
        incident.setStatus(IncidentStatus.PENDING_TRIAGE.name());
        incident.setDedupKey(command.dedupKey());
        incident.setVersion(0);
        incident.setOccurredAt(command.occurredAt());
        incident.setCreatedAt(now);
        incident.setUpdatedAt(now);
        insertIncidentWithRetry(incident);

        AssessmentVO assessment = assessmentPort.record(incident.getId(), command.outcome(), now);

        IncidentStatusLog firstLog = new IncidentStatusLog();
        firstLog.setIncidentId(incident.getId());
        firstLog.setFromStatus(null);
        firstLog.setToStatus(IncidentStatus.PENDING_TRIAGE.name());
        firstLog.setOperatorId(command.reporterId());
        firstLog.setRemark(null);
        firstLog.setCreatedAt(now);
        statusLogMapper.insert(firstLog);

        log.info("incident created: id={}, no={}, reporter={}", incident.getId(), incident.getIncidentNo(),
                command.reporterId());
        return new Outcome(incident, assessment);
    }

    /**
     * 插入工单，并精确区分唯一键冲突：
     * <ul>
     *   <li>{@code uk_biz_incident_dedup} → 用户的重复上报（{@code 40902}）；</li>
     *   <li>{@code uk_biz_incident_no} → 工单号随机段碰撞，换号重试（不得误报为重复上报）；</li>
     *   <li>其他唯一键异常原样抛出，交由全局异常处理器兜底。</li>
     * </ul>
     */
    private void insertIncidentWithRetry(Incident incident) {
        for (int attempt = 1; attempt <= MAX_INCIDENT_NO_ATTEMPTS; attempt++) {
            try {
                incidentMapper.insert(incident);
                return;
            } catch (DuplicateKeyException ex) {
                if (violates(ex, DEDUP_CONSTRAINT)) {
                    throw BusinessException.of(ErrorCode.DUPLICATE_SUBMIT,
                            "同一自然分钟内已上报过相同资产的相同标题，请勿重复提交");
                }
                if (violates(ex, INCIDENT_NO_CONSTRAINT) && attempt < MAX_INCIDENT_NO_ATTEMPTS) {
                    incident.setIncidentNo(incidentNoGenerator.next());
                    continue;
                }
                throw ex;
            }
        }
        throw BusinessException.of(ErrorCode.SYSTEM_ERROR, "工单号生成冲突，请稍后重试");
    }

    private static boolean violates(DuplicateKeyException ex, String constraintName) {
        String message = ex.getMessage();
        return message != null && message.contains(constraintName);
    }
}
