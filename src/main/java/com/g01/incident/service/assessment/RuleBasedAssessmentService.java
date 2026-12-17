package com.g01.incident.service.assessment;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.PageResponse;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.model.row.AssessmentInsertRow;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.service.port.AssessmentPort;
import com.g01.incident.service.rule.LocalRuleEngine;
import com.g01.incident.service.rule.SensitiveTextDetector;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * {@link AssessmentPort} 的正式实现：本地规则引擎（成员 B）。
 *
 * <p>对应 ASM-02／ASM-04：正式上报时必须独立生成并落库首次评估，且主表的
 * 初始建议等级与影响分同步自该首次评估。当前未接入外部模型，因此
 * {@code engine_type} 恒为 {@code RULE_FALLBACK}；接入大模型后应在
 * {@link #evaluate} 中先尝试外部调用，失败或命中敏感内容时再回落到本引擎。
 *
 * <p>事务约定：{@link #record} 与 {@link #markAdopted} 由工单主线在写事务内调用，
 * 使用默认传播行为与工单、状态日志共享同一事务；{@link #evaluate} 只在事务外调用。
 *
 * <p><b>资产启用状态由调用方负责：</b>按 QA-09，停用资产只拦截"新上报"和"上报前预评估"，
 * 历史工单仍允许复评。因此 {@link #evaluate} 不拒绝停用资产，改为在 {@code IncidentRegistrationTx}
 * （上报）与未来的预览接口中各自校验，避免复评路径被误拦。
 */
@Service
public class RuleBasedAssessmentService implements AssessmentPort {

    private static final Logger log = LoggerFactory.getLogger(RuleBasedAssessmentService.class);
    private static final String ENGINE_RULE_FALLBACK = "RULE_FALLBACK";
    private static final String SENSITIVE_NOTICE = "（已检测到敏感内容，强制使用本地规则评估，不外发）";

    private final CollaborationMapper collaborationMapper;

    public RuleBasedAssessmentService(CollaborationMapper collaborationMapper) {
        this.collaborationMapper = collaborationMapper;
    }

    @Override
    public AssessmentOutcome evaluate(long assetId, String title, String description) {
        long startedAt = System.nanoTime();

        AssetRow asset = collaborationMapper.selectAssetById(assetId);
        if (asset == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产不存在");
        }

        int criticality = asset.getCriticality() == null ? 1 : asset.getCriticality();
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate(title, description, criticality);

        String severity = collaborationMapper.selectSeverityCodeByScore(outcome.impactScore());
        if (severity == null) {
            // 分级字典应连续覆盖 0–100；真出现断档时宁可给出兜底等级，也不让上报失败
            log.warn("分级规则未覆盖影响分 {}，临时按 P3 处理，请检查 biz_severity_rule 区间", outcome.impactScore());
            severity = "P3";
        }

        String mitigationSteps = outcome.mitigationSteps();
        if (SensitiveTextDetector.containsSensitive(title, description)) {
            // 当前无外部模型，检测结果只用于留痕；接入模型后此处即"禁止外发"的判定点
            log.info("评估文本含敏感内容，已强制使用本地规则（不外发）");
            mitigationSteps = mitigationSteps + SENSITIVE_NOTICE;
        }

        int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
        return new AssessmentOutcome(ENGINE_RULE_FALLBACK, null, severity, outcome.impactScore(),
                outcome.affectedScope(), outcome.rootCauseGuess(), mitigationSteps, latencyMs);
    }

    @Override
    public AssessmentVO record(long incidentId, AssessmentOutcome outcome, LocalDateTime now) {
        AssessmentInsertRow row = new AssessmentInsertRow();
        row.setIncidentId(incidentId);
        row.setEngineType(outcome.engineType());
        row.setModelName(outcome.modelName());
        row.setSuggestedSeverity(outcome.suggestedSeverity());
        row.setImpactScore(outcome.impactScore());
        row.setAffectedScope(outcome.affectedScope());
        row.setRootCauseGuess(outcome.rootCauseGuess());
        row.setMitigationSteps(outcome.mitigationSteps());
        row.setAdopted(0);
        row.setLatencyMs(outcome.latencyMs());
        row.setCreatedAt(now);
        collaborationMapper.insertAssessment(row);
        return collaborationMapper.selectAssessmentById(row.getId());
    }

    @Override
    public AssessmentVO findById(long assessmentId) {
        return collaborationMapper.selectAssessmentById(assessmentId);
    }

    @Override
    public AssessmentVO findFirstOfIncident(long incidentId) {
        return collaborationMapper.selectFirstAssessment(incidentId);
    }

    @Override
    public PageResponse<AssessmentVO> pageOfIncident(long incidentId, long page, long size) {
        long total = collaborationMapper.countAssessments(incidentId);
        if (total == 0) {
            return PageResponse.empty(page, size);
        }
        long offset = (page - 1) * size;
        List<AssessmentVO> items = collaborationMapper.selectAssessments(incidentId, offset, size);
        return PageResponse.of(items, page, size, total);
    }

    @Override
    public void markAdopted(long assessmentId) {
        collaborationMapper.markAssessmentAdopted(assessmentId);
    }
}
