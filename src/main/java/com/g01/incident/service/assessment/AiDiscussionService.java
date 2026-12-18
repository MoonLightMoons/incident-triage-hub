package com.g01.incident.service.assessment;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.foundation.LocalRuleService;
import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.IncidentAccessGuard;
import com.g01.incident.service.port.AssessmentPort;
import com.g01.incident.service.rule.LocalRuleEngine;
import com.g01.incident.service.rule.SensitiveTextDetector;
import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 工单 AI 多轮研判讨论服务：支持同步与 SSE 实时流式输出纯净 Markdown 研判内容，
 * 并可选择将讨论结论同步记录为新的评估快照（不覆盖已定级快照，模型调用在写事务外完成）。
 */
@Service
public class AiDiscussionService {

    private static final Set<String> DISCUSSABLE = Set.of(
            "PENDING_TRIAGE", "TRIAGED", "IN_PROGRESS", "PENDING_VERIFY");
    private static final int MAX_HISTORY_TURNS = 20;
    private static final long SSE_TIMEOUT_MS = 180_000L;

    public record DiscussionItem(long id,
                                 String role,
                                 long operatorId,
                                 String operatorName,
                                 String content,
                                 Long assessmentId,
                                 String engineType,
                                 String modelName,
                                 Integer latencyMs,
                                 LocalDateTime createdAt) {}

    public record DiscussionExchange(DiscussionItem userMessage,
                                     DiscussionItem assistantMessage,
                                     AssessmentVO assessment) {}

    private record PreparedContext(UserContext.LoginUser user,
                                   Incident ticket,
                                   AssetRow asset,
                                   int criticality,
                                   List<ExternalModel.HistoryTurn> history,
                                   String contextText,
                                   boolean sensitive) {}

    private record FallbackResult(String replyMarkdown, AssessmentPort.AssessmentOutcome outcome) {}

    private final IncidentMapper incidents;
    private final CollaborationMapper collaborationMapper;
    private final IncidentAccessGuard guard;
    private final AssessmentPort assessments;
    private final ExternalModel externalModel;
    private final LocalRuleService localRuleService;
    private final TransactionTemplate writes;
    private final JdbcTemplate db;
    private final Clock clock;

    public AiDiscussionService(IncidentMapper incidents,
                               CollaborationMapper collaborationMapper,
                               IncidentAccessGuard guard,
                               AssessmentPort assessments,
                               ExternalModel externalModel,
                               LocalRuleService localRuleService,
                               TransactionTemplate writes,
                               JdbcTemplate db,
                               Clock clock) {
        this.incidents = incidents;
        this.collaborationMapper = collaborationMapper;
        this.guard = guard;
        this.assessments = assessments;
        this.externalModel = externalModel;
        this.localRuleService = localRuleService;
        this.writes = writes;
        this.db = db;
        this.clock = clock;
    }

    public List<DiscussionItem> list(long incidentId) {
        var user = UserContext.require();
        Incident ticket = incidents.selectById(incidentId);
        checkView(ticket, user);
        return queryDiscussions(incidentId);
    }

    /** 同步多轮讨论（向后兼容非流式调用）。 */
    public DiscussionExchange discuss(long incidentId, String message, boolean generateAssessment) {
        PreparedContext ctx = prepare(incidentId, message);
        long startedAt = System.nanoTime();

        ExternalModel.DiscussionReply llmReply = ctx.sensitive()
                ? null
                : externalModel.discuss(
                        ctx.contextText(), ctx.history(), message, generateAssessment,
                        ctx.ticket().getTitle(), ctx.ticket().getDescription(), ctx.criticality());

        int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
        return persistResult(ctx, incidentId, message, generateAssessment, llmReply, latencyMs);
    }

    /**
     * SSE 流式多轮讨论：先在主线程完成身份、归属与上下文准备，再在虚拟线程消费 Spring AI Flux
     * 实时推送 {@code delta} 增量 Markdown 片段，结束后短事务落库并推送 {@code done} 完整事件。
     */
    public SseEmitter discussStream(long incidentId, String message, boolean generateAssessment) {
        PreparedContext ctx = prepare(incidentId, message);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean disconnected = new AtomicBoolean(false);
        emitter.onCompletion(() -> disconnected.set(true));
        emitter.onTimeout(() -> {
            disconnected.set(true);
            emitter.complete();
        });
        emitter.onError(ex -> disconnected.set(true));

        Thread.ofVirtual().start(() -> {
            long startedAt = System.nanoTime();
            AtomicBoolean streamedAny = new AtomicBoolean(false);
            try {
                ExternalModel.DiscussionReply llmReply = ctx.sensitive()
                        ? null
                        : externalModel.discussStream(
                                ctx.contextText(), ctx.history(), message, generateAssessment,
                                ctx.ticket().getTitle(), ctx.ticket().getDescription(), ctx.criticality(),
                                delta -> {
                                    if (disconnected.get() || delta == null || delta.isEmpty()) return;
                                    streamedAny.set(true);
                                    sendEvent(emitter, disconnected, "delta", Map.of("text", delta));
                                });

                int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
                DiscussionExchange exchange = persistResult(
                        ctx, incidentId, message, generateAssessment, llmReply, latencyMs);

                // 若走本地规则兜底或尚未推过增量，直接把最终 Markdown 作为一段 delta 推给前端
                if (!streamedAny.get() && !disconnected.get()) {
                    sendEvent(emitter, disconnected, "delta", Map.of("text", exchange.assistantMessage().content()));
                }
                if (!disconnected.get()) {
                    sendEvent(emitter, disconnected, "done", exchange);
                    emitter.complete();
                }
            } catch (Exception ex) {
                if (!disconnected.get()) {
                    String msg = ex instanceof BusinessException ? ex.getMessage() : "AI 讨论处理失败，请重试";
                    sendEvent(emitter, disconnected, "error", Map.of("message", msg));
                    emitter.complete();
                }
            }
        });
        return emitter;
    }

    private PreparedContext prepare(long incidentId, String message) {
        var user = UserContext.require();
        Incident before = incidents.selectById(incidentId);
        checkDiscussable(before, user);

        AssetRow asset = collaborationMapper.selectAssetById(before.getAssetId());
        if (asset == null) {
            throw BusinessException.of(ErrorCode.PARAM_INVALID, "关联资产不存在");
        }
        int criticality = asset.getCriticality() == null ? 1 : asset.getCriticality();
        List<DiscussionItem> existing = queryDiscussions(incidentId);
        List<ExternalModel.HistoryTurn> history = existing.stream()
                .skip(Math.max(0, existing.size() - MAX_HISTORY_TURNS))
                .map(item -> new ExternalModel.HistoryTurn(item.role(), item.content()))
                .toList();

        String contextText = buildIncidentContext(before, asset, criticality);
        boolean sensitive = SensitiveTextDetector.containsSensitive(before.getTitle(), before.getDescription())
                || SensitiveTextDetector.containsSensitive(message, asset.getCategory());
        return new PreparedContext(user, before, asset, criticality, history, contextText, sensitive);
    }

    private DiscussionExchange persistResult(PreparedContext ctx,
                                             long incidentId,
                                             String message,
                                             boolean generateAssessment,
                                             ExternalModel.DiscussionReply llmReply,
                                             int latencyMs) {
        final String replyText;
        final AssessmentPort.AssessmentOutcome outcome;
        if (llmReply != null) {
            replyText = llmReply.reply();
            var s = llmReply.suggestion();
            outcome = new AssessmentPort.AssessmentOutcome(
                    "LLM_API", s.model(), s.severity(), s.score(), s.scope(), s.cause(), s.steps(), latencyMs);
        } else {
            FallbackResult fallback = buildLocalFallback(ctx, message, latencyMs);
            replyText = fallback.replyMarkdown();
            outcome = fallback.outcome();
        }

        var user = ctx.user();
        return writes.execute(tx -> {
            var roles = db.queryForList("""
                    SELECT role FROM sys_user WHERE id=? AND status=1 AND token_version=? FOR SHARE
                    """, String.class, user.userId(), user.tokenVersion());
            if (roles.isEmpty()) throw new BusinessException(ErrorCode.AUTH_FAILED);
            if (!roles.getFirst().equals(user.role().name())) throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);

            Incident current = incidents.selectForUpdate(incidentId);
            checkDiscussable(current, user);

            LocalDateTime userTime = LocalDateTime.now(clock);
            LocalDateTime assistantTime = userTime.plusNanos(1_000_000L);
            AssessmentVO createdAssessment = generateAssessment
                    ? assessments.record(incidentId, outcome, assistantTime)
                    : null;

            long userMsgId = insertDiscussion(incidentId, "USER", user.userId(), message,
                    null, null, null, null, userTime);
            long assistantMsgId = insertDiscussion(incidentId, "ASSISTANT", user.userId(), replyText,
                    createdAssessment == null ? null : createdAssessment.getId(),
                    outcome.engineType(), outcome.modelName(), latencyMs, assistantTime);

            String operatorName = queryRealName(user.userId());
            DiscussionItem userItem = new DiscussionItem(userMsgId, "USER", user.userId(), operatorName,
                    message, null, null, null, null, userTime);
            DiscussionItem assistantItem = new DiscussionItem(assistantMsgId, "ASSISTANT", user.userId(), operatorName,
                    replyText, createdAssessment == null ? null : createdAssessment.getId(),
                    outcome.engineType(), outcome.modelName(), latencyMs, assistantTime);
            return new DiscussionExchange(userItem, assistantItem, createdAssessment);
        });
    }

    private FallbackResult buildLocalFallback(PreparedContext ctx, String message, int latencyMs) {
        String combinedDesc = ctx.ticket().getDescription() + "\n" + message;
        LocalRuleEngine.Outcome local = LocalRuleEngine.evaluate(
                ctx.ticket().getTitle(), combinedDesc, ctx.criticality(), localRuleService.getForEvaluation());
        String severity = collaborationMapper.selectSeverityCodeByScore(local.impactScore());
        if (severity == null) severity = "P3";
        String steps = ctx.sensitive()
                ? local.mitigationSteps() + "（已检测到敏感内容，强制使用本地规则评估，不外发）"
                : local.mitigationSteps();
        AssessmentPort.AssessmentOutcome outcome = new AssessmentPort.AssessmentOutcome(
                "RULE_FALLBACK", null, severity, local.impactScore(),
                local.affectedScope(), local.rootCauseGuess(), steps, latencyMs);
        String reasonHint = ctx.sensitive()
                ? "> 检测到敏感文本，已按安全策略切换为**本地规则引擎**（不外发外部模型）。"
                : "> 当前未启用外部大模型或外部服务暂不可用，已结合你补充的线索使用**本地规则引擎**重新核算。";
        String matched = local.matchedKeyword() == null
                ? "未命中高危信号词，按资产重要度基础分评估"
                : "命中信号词 `" + local.matchedKeyword() + "`";
        String markdown = String.format(
                "%s\n\n### 本地规则重算结论\n\n"
                        + "综合本单信息与你的补充说明（%s），当前建议等级为 **%s**（影响分 **%d / 100**）。\n\n"
                        + "- **影响范围**：%s\n"
                        + "- **根因推测**：%s\n"
                        + "- **处置建议**：%s",
                reasonHint, matched, severity, local.impactScore(),
                local.affectedScope(), local.rootCauseGuess(), steps);
        return new FallbackResult(truncate(markdown, 3900), outcome);
    }

    private static void sendEvent(SseEmitter emitter, AtomicBoolean disconnected, String name, Object data) {
        if (disconnected.get()) return;
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            disconnected.set(true);
        }
    }

    private String buildIncidentContext(Incident ticket, AssetRow asset, int criticality) {
        StringBuilder sb = new StringBuilder();
        sb.append("工单号：").append(ticket.getIncidentNo()).append('\n');
        sb.append("当前状态：").append(ticket.getStatus()).append('\n');
        sb.append("标题：").append(ticket.getTitle()).append('\n');
        sb.append("故障描述：").append(ticket.getDescription()).append('\n');
        sb.append(String.format("关联资产：%s（%s），类别：%s，重要度：%d/5，响应 SLA：%d 分钟\n",
                asset.getAssetName(), asset.getAssetCode(), asset.getCategory(),
                criticality, asset.getSlaResponseMin() == null ? 0 : asset.getSlaResponseMin()));
        if (ticket.getFinalSeverity() != null) {
            sb.append("当前人工最终等级：").append(ticket.getFinalSeverity());
            if (ticket.getTriageReason() != null && !ticket.getTriageReason().isBlank()) {
                sb.append("（理由：").append(ticket.getTriageReason()).append("）");
            }
            sb.append('\n');
        }

        var latestPage = assessments.pageOfIncident(ticket.getId(), 1, 1);
        if (latestPage.items() != null && !latestPage.items().isEmpty()) {
            AssessmentVO latest = latestPage.items().getFirst();
            sb.append(String.format("最近一次评估（#%d，%s）：建议 %s，影响分 %d/100；影响范围：%s；根因推测：%s；处置建议：%s\n",
                    latest.getId(), latest.getEngineType(), latest.getSuggestedSeverity(), latest.getImpactScore(),
                    latest.getAffectedScope(), latest.getRootCauseGuess(), latest.getMitigationSteps()));
        }

        List<String> recentActions = db.query("""
                SELECT action_type, action_detail, verify_method, expected_result
                FROM biz_incident_action
                WHERE incident_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 5
                """, (rs, i) -> {
            String line = "[" + rs.getString("action_type") + "] " + rs.getString("action_detail");
            String vm = rs.getString("verify_method");
            if (vm != null && !vm.isBlank()) {
                line += "（验证方法：" + vm + "；预期：" + rs.getString("expected_result") + "）";
            }
            return line;
        }, ticket.getId());
        if (!recentActions.isEmpty()) {
            sb.append("近期现场处置记录（最新在前）：\n");
            for (String line : recentActions) {
                sb.append("- ").append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private List<DiscussionItem> queryDiscussions(long incidentId) {
        return db.query("""
                SELECT d.id, d.role, d.operator_id, u.real_name AS operator_name,
                       d.content, d.assessment_id, d.engine_type, d.model_name, d.latency_ms, d.created_at
                FROM biz_ai_discussion d
                JOIN sys_user u ON u.id = d.operator_id
                WHERE d.incident_id = ?
                ORDER BY d.created_at ASC, d.id ASC
                """, (rs, i) -> new DiscussionItem(
                rs.getLong("id"),
                rs.getString("role"),
                rs.getLong("operator_id"),
                rs.getString("operator_name"),
                rs.getString("content"),
                rs.getObject("assessment_id") == null ? null : rs.getLong("assessment_id"),
                rs.getString("engine_type"),
                rs.getString("model_name"),
                rs.getObject("latency_ms") == null ? null : rs.getInt("latency_ms"),
                rs.getTimestamp("created_at").toLocalDateTime()
        ), incidentId);
    }

    private long insertDiscussion(long incidentId, String role, long operatorId, String content,
                                  Long assessmentId, String engineType, String modelName,
                                  Integer latencyMs, LocalDateTime createdAt) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO biz_ai_discussion
                    (incident_id, role, operator_id, content, assessment_id, engine_type, model_name, latency_ms, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, incidentId);
            ps.setString(2, role);
            ps.setLong(3, operatorId);
            ps.setString(4, truncate(content, 4000));
            if (assessmentId == null) ps.setNull(5, java.sql.Types.BIGINT); else ps.setLong(5, assessmentId);
            if (engineType == null) ps.setNull(6, java.sql.Types.VARCHAR); else ps.setString(6, engineType);
            if (modelName == null) ps.setNull(7, java.sql.Types.VARCHAR); else ps.setString(7, modelName);
            if (latencyMs == null) ps.setNull(8, java.sql.Types.INTEGER); else ps.setInt(8, latencyMs);
            ps.setTimestamp(9, Timestamp.valueOf(createdAt));
            return ps;
        }, keys);
        Number key = keys.getKey();
        return key == null ? 0L : key.longValue();
    }

    private String queryRealName(long userId) {
        List<String> names = db.queryForList("SELECT real_name FROM sys_user WHERE id = ?", String.class, userId);
        return names.isEmpty() ? "" : names.getFirst();
    }

    private void checkView(Incident item, UserContext.LoginUser user) {
        if (item == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (user.role() == UserRole.REPORTER) throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        guard.assertViewable(item, user.role(), user.userId());
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private void checkDiscussable(Incident item, UserContext.LoginUser user) {
        checkView(item, user);
        if (!DISCUSSABLE.contains(item.getStatus())) {
            throw new BusinessException(ErrorCode.STATUS_CONFLICT, "当前工单状态不支持发起 AI 讨论");
        }
    }
}
