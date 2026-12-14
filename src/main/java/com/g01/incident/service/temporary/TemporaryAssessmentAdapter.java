package com.g01.incident.service.temporary;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.PageResponse;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.model.row.AssessmentInsertRow;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.service.port.AssessmentPort;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 评估端口的<b>临时</b>实现，等成员 C 交付正式实现后自动让位。
 *
 * <p>它只做两件最低限度的事，以便 B 能在没有 C 的情况下跑通工单主线：
 * <ol>
 *   <li>评分：仅用资产重要度 {@code (criticality - 1) × 10} 得到 0–100 的影响分，
 *       <b>不做</b>关键词识别；等级通过查询 {@code biz_severity_rule} 映射，
 *       因此不违反“阈值不得硬编码”的约定；</li>
 *   <li>落库：按 C 的表结构写入评估记录，{@code engine_type} 固定为 {@code RULE_FALLBACK}。</li>
 * </ol>
 *
 * <p><b>验收注意：</b>本实现仅覆盖 RULE_FALLBACK 的骨架，无法通过 QA-22 的关键词边界用例。
 * 成员 C 接入真实规则引擎后，请删除本类与 {@link TemporaryCollaborationConfig}。
 */
class TemporaryAssessmentAdapter implements AssessmentPort {

    private static final Logger log = LoggerFactory.getLogger(TemporaryAssessmentAdapter.class);
    private static final String PENDING = "待确认";

    private final CollaborationMapper collaborationMapper;
    private final Clock clock;

    TemporaryAssessmentAdapter(CollaborationMapper collaborationMapper, Clock clock) {
        this.collaborationMapper = collaborationMapper;
        this.clock = clock;
    }

    @Override
    public AssessmentOutcome evaluate(long assetId, String title, String description) {
        long startedAt = System.nanoTime();
        AssetRow asset = collaborationMapper.selectAssetById(assetId);
        if (asset == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产不存在");
        }
        int criticality = asset.getCriticality() == null ? 1 : asset.getCriticality();
        int impactScore = Math.max(0, Math.min(100, (criticality - 1) * 10));

        String severity = collaborationMapper.selectSeverityCodeByScore(impactScore);
        if (severity == null) {
            log.warn("分级规则未覆盖影响分 {}（biz_severity_rule 区间可能不完整），临时按 P3 处理", impactScore);
            severity = "P3";
        }
        int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
        return new AssessmentOutcome("RULE_FALLBACK", null, severity, impactScore,
                PENDING, PENDING, PENDING, latencyMs);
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

    /** 供单元测试替换时钟。 */
    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
