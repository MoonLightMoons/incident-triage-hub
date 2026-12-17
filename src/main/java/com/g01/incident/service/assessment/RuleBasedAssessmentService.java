package com.g01.incident.service.assessment;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.PageResponse;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.foundation.LocalRuleService;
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

/** 新建与预览限定启用资产，历史复评允许停用资产。三者共用同一评估流程。 */
@Service
public class RuleBasedAssessmentService implements AssessmentPort {

    private static final Logger log = LoggerFactory.getLogger(RuleBasedAssessmentService.class);
    private static final String ENGINE_RULE_FALLBACK = "RULE_FALLBACK";
    private static final String SENSITIVE_NOTICE = "（已检测到敏感内容，强制使用本地规则评估，不外发）";

    private final CollaborationMapper collaborationMapper;

    private final ExternalModel model;

    private final LocalRuleService localRuleService;

    public RuleBasedAssessmentService(CollaborationMapper collaborationMapper,
                                      ExternalModel model,
                                      LocalRuleService localRuleService) {
        this.model = model;
        this.collaborationMapper = collaborationMapper;
        this.localRuleService = localRuleService;
    }

    @Override
    public AssessmentOutcome evaluate(long assetId, String title, String description) {
        return assess(assetId, title, description, false);
    }

    @Override
    public AssessmentOutcome reassess(long assetId, String title, String description) {
        return assess(assetId, title, description, true);
    }

    private AssessmentOutcome assess(long assetId, String title, String description, boolean historical) {
        long startedAt = System.nanoTime();

        AssetRow asset = collaborationMapper.selectAssetById(assetId);
        if (asset == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产不存在");
        }

        int criticality = asset.getCriticality() == null ? 1 : asset.getCriticality();
        if (!historical && !Integer.valueOf(1).equals(asset.getStatus())) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "资产已停用");
        }
        boolean sensitive = SensitiveTextDetector.containsSensitive(title, description)
                || SensitiveTextDetector.containsSensitive(asset.getCategory(), null);
        var suggestion = sensitive ? null : model.suggest(title, description, asset.getCategory(), criticality);
        if (suggestion != null && suggestion.severity().equals(
                collaborationMapper.selectSeverityCodeByScore(suggestion.score()))) {
            return new AssessmentOutcome("LLM_API", suggestion.model(), suggestion.severity(), suggestion.score(),
                    suggestion.scope(), suggestion.cause(), suggestion.steps(),
                    (int) ((System.nanoTime() - startedAt) / 1_000_000L));
        }
        LocalRuleEngine.Outcome outcome = LocalRuleEngine.evaluate(
                title, description, criticality, localRuleService.getForEvaluation());

        String severity = collaborationMapper.selectSeverityCodeByScore(outcome.impactScore());
        if (severity == null) {
            // 分级字典应连续覆盖 0–100；真出现断档时宁可给出兜底等级，也不让上报失败
            log.warn("分级规则未覆盖影响分 {}，临时按 P3 处理，请检查 biz_severity_rule 区间", outcome.impactScore());
            severity = "P3";
        }

        String mitigationSteps = outcome.mitigationSteps();
        if (sensitive) {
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
