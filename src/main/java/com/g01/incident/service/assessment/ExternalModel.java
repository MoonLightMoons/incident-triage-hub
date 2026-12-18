package com.g01.incident.service.assessment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g01.incident.foundation.CatalogService;
import com.g01.incident.foundation.LlmConfigService;
import com.g01.incident.foundation.LlmConfigService.RuntimeConfig;
import com.g01.incident.foundation.LocalRuleService;
import com.g01.incident.foundation.Models.Rule;
import com.g01.incident.service.rule.LocalRuleEngine;
import com.g01.incident.service.rule.SensitiveTextDetector;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 外部大模型评估与多轮流式讨论客户端（基于 Spring AI 1.0.3 OpenAI ChatClient）。
 *
 * <p>动态读取 {@link LlmConfigService} 最新配置并按配置指纹热重建客户端；
 * 多轮讨论直接输出纯净 Markdown，通过末尾轻量标记携带结构化评估，避免大 JSON 被截断并原生支持 SSE 流式输出。
 */
@Component
public class ExternalModel {

    private static final Logger log = LoggerFactory.getLogger(ExternalModel.class);
    static final String ASSESSMENT_START = "<!--ASSESSMENT_JSON-->";
    static final String ASSESSMENT_END = "<!--/ASSESSMENT_JSON-->";
    private static final Pattern SCORE_IN_TEXT = Pattern.compile("(?:影响分|评分|得分)[^\\d]{0,8}(\\d{1,3})");
    private static final Pattern SEVERITY_IN_TEXT = Pattern.compile("\\b(P[0-3])\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern JSON_SCORE_FIELD = Pattern.compile("\"impactScore\"\\s*:\\s*\"?(\\d{1,3}(?:\\.\\d+)?)\"?");
    private static final Pattern JSON_SEVERITY_FIELD = Pattern.compile("\"suggestedSeverity\"\\s*:\\s*\"(P[0-3])\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRET_IN_LOG = Pattern.compile("(?i)(Bearer\\s+[A-Za-z0-9._\\-]+|sk-[A-Za-z0-9_\\-]{6,})");

    public record ConnectionTestResult(boolean ok, String modelName, int latencyMs, String message) {}

    record Suggestion(String model, String severity, int score, String scope, String cause, String steps) {}

    record HistoryTurn(String role, String content) {}

    record DiscussionReply(String model, String reply, Suggestion suggestion) {}

    private record CachedClient(RuntimeConfig config, ChatClient client) {}

    private final CatalogService catalog;
    private final ObjectMapper json;
    private final Supplier<RuntimeConfig> configSupplier;
    private final Supplier<LocalRuleEngine.Config> localRuleSupplier;
    private volatile CachedClient cached;

    @Autowired
    ExternalModel(CatalogService catalog,
                  ObjectMapper mapper,
                  LlmConfigService llmConfigService,
                  LocalRuleService localRuleService) {
        this(catalog, mapper, llmConfigService::getForRuntime, localRuleService::getForEvaluation);
    }

    /** 供单元测试直接注入静态配置使用。 */
    ExternalModel(CatalogService catalog, ObjectMapper mapper, RuntimeConfig fixedConfig) {
        this(catalog, mapper, () -> fixedConfig, LocalRuleEngine::defaultConfig);
    }

    private ExternalModel(CatalogService catalog,
                          ObjectMapper mapper,
                          Supplier<RuntimeConfig> configSupplier,
                          Supplier<LocalRuleEngine.Config> localRuleSupplier) {
        this.catalog = catalog;
        this.json = mapper;
        this.configSupplier = configSupplier;
        this.localRuleSupplier = localRuleSupplier;
    }

    private CachedClient resolveClient() {
        RuntimeConfig current = configSupplier.get();
        if (current == null || !current.enabled()) {
            return null;
        }
        CachedClient existing = cached;
        if (existing != null && existing.config().equals(current)) {
            return existing;
        }
        ChatClient built = buildChatClient(current);
        if (built == null) {
            return null;
        }
        CachedClient next = new CachedClient(current, built);
        cached = next;
        return next;
    }

    private ChatClient buildChatClient(RuntimeConfig cfg) {
        String base = cfg.baseUrl() == null ? "" : cfg.baseUrl().strip();
        String key = cfg.apiKey() == null ? "" : cfg.apiKey().strip();
        String model = cfg.modelName() == null ? "" : cfg.modelName().strip();
        if (base.isBlank() || key.isBlank() || model.isBlank()
                || cfg.connectTimeoutMs() <= 0 || cfg.readTimeoutMs() <= 0) {
            return null;
        }
        String normalizedBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        try {
            URI uri = URI.create(normalizedBase);
            String scheme = uri.getScheme();
            if (uri.getHost() == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                return null;
            }
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(cfg.connectTimeoutMs());
            factory.setReadTimeout(cfg.readTimeoutMs());

            HttpClient jdkHttp = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(cfg.connectTimeoutMs()))
                    .build();

            OpenAiApi openAiApi = OpenAiApi.builder()
                    .baseUrl(normalizedBase)
                    .completionsPath("/chat/completions")
                    .apiKey(key)
                    .restClientBuilder(RestClient.builder().requestFactory(factory))
                    .webClientBuilder(WebClient.builder().clientConnector(new JdkClientHttpConnector(jdkHttp)))
                    .build();

            OpenAiChatOptions.Builder optBuilder = OpenAiChatOptions.builder()
                    .model(model)
                    .temperature(cfg.temperature());
            if (cfg.maxTokens() != null && cfg.maxTokens() > 0) {
                optBuilder.maxTokens(cfg.maxTokens());
            }

            OpenAiChatModel chatModel = OpenAiChatModel.builder()
                    .openAiApi(openAiApi)
                    .defaultOptions(optBuilder.build())
                    .build();

            return ChatClient.builder(chatModel).build();
        } catch (IllegalArgumentException invalidConfig) {
            return null;
        }
    }

    /** 供管理员在配置页测试当前或未保存的模型连通性（不落库、不暴露密钥）。 */
    public ConnectionTestResult testConnection(RuntimeConfig cfg) {
        long startedAt = System.nanoTime();
        String modelName = cfg == null || cfg.modelName() == null ? "" : cfg.modelName().strip();
        if (cfg == null) {
            return new ConnectionTestResult(false, "", 0, "缺少模型配置");
        }
        RuntimeConfig probeCfg = new RuntimeConfig(
                true,
                cfg.baseUrl(),
                cfg.apiKey(),
                cfg.modelName(),
                0.0,
                16,
                cfg.connectTimeoutMs(),
                cfg.readTimeoutMs(),
                "",
                cfg.source()
        );
        ChatClient probeClient = buildChatClient(probeCfg);
        if (probeClient == null) {
            return new ConnectionTestResult(false, modelName, 0, "服务地址、模型名称或 API Key 配置不完整");
        }
        try {
            String reply = probeClient.prompt()
                    .user("请仅回复 OK")
                    .call()
                    .content();
            int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
            String preview = reply == null || reply.isBlank() ? "已响应" : "响应正常：" + truncate(reply.strip(), 40);
            return new ConnectionTestResult(true, modelName, latencyMs, preview);
        } catch (Exception ex) {
            int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
            String safeErr = sanitizeError(ex);
            log.warn("外部模型连通性测试失败: model={}, baseUrl={}, error={}", modelName, cfg.baseUrl(), safeErr);
            return new ConnectionTestResult(false, modelName, latencyMs, "连接失败：" + safeErr);
        }
    }

    Suggestion suggest(String title, String description, String category, int criticality) {
        CachedClient resolved = resolveClient();
        if (resolved == null) return null;
        List<Rule> rules = catalog.rules(false);
        if (rules.stream().anyMatch(r -> SensitiveTextDetector.containsSensitive(r.severityName(), r.aiPromptHint()))) {
            return null;
        }
        try {
            String customPrompt = resolved.config().systemPrompt();
            String rolePrefix = (customPrompt == null || customPrompt.isBlank())
                    ? LlmConfigService.DEFAULT_SYSTEM_PROMPT
                    : customPrompt;
            String instruction = rolePrefix + "\n\n" + """
                    请根据分级规则评估故障，返回紧凑的单个 JSON 对象（不要换行展开过多废话，所有文本字段均为字符串，不要返回数组）：
                    - impactScore：0-100 整数
                    - suggestedSeverity：P0/P1/P2/P3（与分数区间一致）
                    - affectedScope：简明中文文本（支持 Markdown）
                    - rootCauseGuess：简明中文文本（支持 Markdown，线索不足写待确认）
                    - mitigationSteps：简明中文文本（可用 Markdown 编号列表分条列出）
                    分级规则如下：
                    """ + rulesJson(rules);
            String input = json.writeValueAsString(Map.of("title", title, "description", description,
                    "category", category, "criticality", criticality));

            String content = resolved.client().prompt()
                    .system(instruction)
                    .user(input)
                    .call()
                    .content();
            return parseLenient(content, resolved.config().modelName(), rules, title, description, criticality);
        } catch (Exception ex) {
            log.warn("外部模型评估调用失败，已降级本地规则: model={}, baseUrl={}, error={}",
                    resolved.config().modelName(), resolved.config().baseUrl(), sanitizeError(ex));
            return null;
        }
    }

    /** 同步多轮讨论（直接输出纯净 Markdown，可选附带隐藏结构化评估块）。 */
    DiscussionReply discuss(String incidentContext,
                            List<HistoryTurn> history,
                            String userMessage,
                            boolean includeAssessmentBlock,
                            String title,
                            String description,
                            int criticality) {
        CachedClient resolved = resolveClient();
        if (resolved == null) return null;
        List<Rule> rules = catalog.rules(false);
        if (rules.stream().anyMatch(r -> SensitiveTextDetector.containsSensitive(r.severityName(), r.aiPromptHint()))) {
            return null;
        }
        try {
            List<Message> messages = buildDiscussionMessages(
                    resolved.config(), rules, incidentContext, history, userMessage, includeAssessmentBlock);
            String content = resolved.client().prompt()
                    .messages(messages)
                    .call()
                    .content();
            return parseMarkdownDiscussion(content, resolved.config().modelName(), rules, title,
                    description + "\n" + userMessage, criticality);
        } catch (Exception ex) {
            log.warn("外部模型讨论调用失败，已降级本地规则: model={}, baseUrl={}, error={}",
                    resolved.config().modelName(), resolved.config().baseUrl(), sanitizeError(ex));
            return null;
        }
    }

    /**
     * 流式多轮讨论：通过 Spring AI {@code stream().content()} 实时输出纯净 Markdown 增量片段，
     * 自动屏蔽末尾隐藏评估标记不暴露到聊天气泡中，流结束后返回完整讨论回复与结构化评估。
     */
    DiscussionReply discussStream(String incidentContext,
                                  List<HistoryTurn> history,
                                  String userMessage,
                                  boolean includeAssessmentBlock,
                                  String title,
                                  String description,
                                  int criticality,
                                  Consumer<String> onDelta) {
        CachedClient resolved = resolveClient();
        if (resolved == null) return null;
        List<Rule> rules = catalog.rules(false);
        if (rules.stream().anyMatch(r -> SensitiveTextDetector.containsSensitive(r.severityName(), r.aiPromptHint()))) {
            return null;
        }
        StringBuilder full = new StringBuilder();
        StringBuilder pending = new StringBuilder();
        boolean[] hiddenStarted = {false};
        try {
            List<Message> messages = buildDiscussionMessages(
                    resolved.config(), rules, incidentContext, history, userMessage, includeAssessmentBlock);

            Iterable<String> chunks = resolved.client().prompt()
                    .messages(messages)
                    .stream()
                    .content()
                    .timeout(Duration.ofMillis(resolved.config().readTimeoutMs()))
                    .toIterable();

            for (String chunk : chunks) {
                if (chunk == null || chunk.isEmpty()) continue;
                full.append(chunk);
                if (hiddenStarted[0]) continue;
                pending.append(chunk);

                int markerIdx = pending.indexOf(ASSESSMENT_START);
                if (markerIdx >= 0) {
                    if (markerIdx > 0) {
                        onDelta.accept(pending.substring(0, markerIdx));
                    }
                    pending.setLength(0);
                    hiddenStarted[0] = true;
                    continue;
                }
                // 保留末尾可能与 ASSESSMENT_START 前缀重叠的字符，避免半截标记泄露到气泡
                int safeLen = pending.length() - (ASSESSMENT_START.length() - 1);
                if (safeLen > 0) {
                    onDelta.accept(pending.substring(0, safeLen));
                    pending.delete(0, safeLen);
                }
            }
            if (!hiddenStarted[0] && !pending.isEmpty()) {
                onDelta.accept(pending.toString());
            }

            if (full.isEmpty()) return null;
            return parseMarkdownDiscussion(full.toString(), resolved.config().modelName(), rules, title,
                    description + "\n" + userMessage, criticality);
        } catch (Exception ex) {
            log.warn("外部模型流式讨论异常: model={}, baseUrl={}, streamedChars={}, error={}",
                    resolved.config().modelName(), resolved.config().baseUrl(), full.length(), sanitizeError(ex));
            // 若已推过部分可见内容则保留已输出分析，避免前端画面突然被本地规则文案覆盖
            if (!full.isEmpty()) {
                if (!hiddenStarted[0] && !pending.isEmpty()) {
                    onDelta.accept(pending.toString());
                }
                return parseMarkdownDiscussion(full.toString(), resolved.config().modelName(), rules, title,
                        description + "\n" + userMessage, criticality);
            }
            return null;
        }
    }

    private List<Message> buildDiscussionMessages(RuntimeConfig cfg,
                                                  List<Rule> rules,
                                                  String incidentContext,
                                                  List<HistoryTurn> history,
                                                  String userMessage,
                                                  boolean includeAssessmentBlock) throws Exception {
        String customPrompt = cfg.systemPrompt();
        String rolePrefix = (customPrompt == null || customPrompt.isBlank())
                ? LlmConfigService.DEFAULT_SYSTEM_PROMPT
                : customPrompt;

        StringBuilder sys = new StringBuilder(rolePrefix).append("\n\n");
        sys.append("""
                你正在与评估师针对一件故障工单进行多轮研判讨论。请结合工单详情、关联资产、历史评估、现场处置记录及过往对话，直接用清晰、结构化的 **Markdown**（如小标题、加粗要点、分点列表）回应评估师的疑问或新线索。
                严禁把整个回复包在 JSON 中，直接输出面向运维人员阅读的中文 Markdown 分析。
                """);
        if (includeAssessmentBlock) {
            sys.append("\n请在 Markdown 回复的**最末尾**另起一行，严格按如下隐藏标记附带一行精简 JSON（仅供系统提取评分快照，不要放在代码块中）：\n")
                    .append(ASSESSMENT_START)
                    .append("{\"impactScore\":整数0到100,\"suggestedSeverity\":\"P0或P1或P2或P3\",\"affectedScope\":\"简要影响范围\",\"rootCauseGuess\":\"简要根因推测\",\"mitigationSteps\":\"简要处置建议\"}")
                    .append(ASSESSMENT_END)
                    .append('\n');
        }
        sys.append("\n当前四档分级规则如下：\n").append(rulesJson(rules));

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(sys.toString()));
        messages.add(new UserMessage("以下是本次讨论所围绕的工单背景与最新上下文，请在后续所有对话中以此为依据：\n" + incidentContext));
        if (history != null) {
            for (HistoryTurn turn : history) {
                if (turn == null || turn.content() == null || turn.content().isBlank()) continue;
                if ("ASSISTANT".equalsIgnoreCase(turn.role())) {
                    messages.add(new AssistantMessage(turn.content()));
                } else {
                    messages.add(new UserMessage(turn.content()));
                }
            }
        }
        messages.add(new UserMessage(userMessage));
        return messages;
    }

    private String rulesJson(List<Rule> rules) throws Exception {
        return json.writeValueAsString(rules.stream().map(rule -> Map.of(
                "severity", rule.severityCode(), "min", rule.scoreMin(), "max", rule.scoreMax(),
                "hint", rule.aiPromptHint() == null ? "" : rule.aiPromptHint())).toList());
    }

    DiscussionReply parseMarkdownDiscussion(String rawContent, String modelName, List<Rule> rules,
                                            String title, String combinedDescription, int criticality) {
        if (rawContent == null || rawContent.isBlank()) return null;
        String trimmed = rawContent.strip();

        // 1. 优先提取末尾隐藏标记中的结构化评估块
        String visibleMarkdown = trimmed;
        String assessmentJson = null;
        int startIdx = trimmed.indexOf(ASSESSMENT_START);
        if (startIdx >= 0) {
            visibleMarkdown = trimmed.substring(0, startIdx).strip();
            int jsonStart = startIdx + ASSESSMENT_START.length();
            int endIdx = trimmed.indexOf(ASSESSMENT_END, jsonStart);
            assessmentJson = (endIdx > jsonStart ? trimmed.substring(jsonStart, endIdx) : trimmed.substring(jsonStart)).strip();
        } else {
            // 兜底：若某些模型仍习惯返回 {"reply": "..."} JSON，自动解包出 reply 文本，绝不把原始 JSON 壳露给用户
            JsonNode legacy = tryExtractJsonObject(trimmed);
            if (legacy != null && legacy.isObject() && legacy.has("reply")) {
                String unpacked = readOptionalText(legacy, "reply", 3800);
                if (unpacked != null && !unpacked.isBlank()) {
                    visibleMarkdown = unpacked;
                    assessmentJson = trimmed;
                }
            }
        }

        Suggestion suggestion = null;
        if (assessmentJson != null && !assessmentJson.isBlank()) {
            suggestion = parseLenient(assessmentJson, modelName, rules, title, combinedDescription, criticality);
        }
        if (suggestion == null) {
            // 模型未附带结构化块或被截断时，从 Markdown 正文中提取提到的分数/等级，缺省按本地规则补齐
            suggestion = extractSuggestionFromMarkdown(visibleMarkdown, modelName, rules, title, combinedDescription, criticality);
        }

        if (visibleMarkdown.isBlank()) {
            visibleMarkdown = String.format("综合评估为 **%s**（影响分 **%d / 100**）。\n\n- **影响范围**：%s\n- **根因推测**：%s\n- **处置建议**：%s",
                    suggestion.severity(), suggestion.score(),
                    suggestion.scope(), suggestion.cause(), suggestion.steps());
        }
        return new DiscussionReply(truncate(modelName, 64), truncate(visibleMarkdown, 3900), suggestion);
    }

    private Suggestion extractSuggestionFromMarkdown(String markdown, String modelName, List<Rule> rules,
                                                     String title, String combinedDescription, int criticality) {
        Integer score = null;
        Matcher sm = SCORE_IN_TEXT.matcher(markdown);
        if (sm.find()) {
            try {
                score = Math.max(0, Math.min(100, Integer.parseInt(sm.group(1))));
            } catch (NumberFormatException ignored) {
                score = null;
            }
        }
        String hintSev = null;
        Matcher lvm = SEVERITY_IN_TEXT.matcher(markdown);
        if (lvm.find()) {
            hintSev = lvm.group(1).toUpperCase();
        }
        if (score == null && hintSev != null) {
            score = midpointBySeverity(hintSev, rules);
        }
        if (score == null) {
            score = LocalRuleEngine.evaluate(title, combinedDescription, criticality, localRuleSupplier.get()).impactScore();
        }
        String severity = mapSeverity(score, rules, hintSev);
        return new Suggestion(
                truncate(modelName, 64),
                severity,
                score,
                LocalRuleEngine.PENDING,
                LocalRuleEngine.PENDING,
                truncate(markdown, 2000)
        );
    }

    /** 宽松提取模型结果：支持完整 JSON（含数组字段自动转 Markdown 列表）、被 maxTokens 截断的半截 JSON，以及纯自然语言回复。 */
    Suggestion parseLenient(String rawContent, String modelName, List<Rule> rules,
                            String title, String description, int criticality) {
        if (rawContent == null || rawContent.isBlank()) return null;
        String trimmed = rawContent.strip();
        JsonNode node = tryExtractJsonObject(trimmed);
        if (node != null && node.isObject()) {
            Integer score = readScore(node.path("impactScore"));
            String rawSeverity = readOptionalText(node, "suggestedSeverity", 8);
            if (score == null) {
                score = midpointBySeverity(rawSeverity, rules);
            }
            if (score == null) {
                score = LocalRuleEngine.evaluate(title, description, criticality, localRuleSupplier.get()).impactScore();
            }
            score = Math.max(0, Math.min(100, score));
            String severity = mapSeverity(score, rules, rawSeverity);
            String scope = fallbackText(readTextOrList(node.path("affectedScope"), 1000));
            String cause = fallbackText(readTextOrList(node.path("rootCauseGuess"), 1000));
            String steps = fallbackText(readTextOrList(node.path("mitigationSteps"), 2000));
            return new Suggestion(truncate(modelName, 64), severity, score, scope, cause, steps);
        }

        // 若模型输出看似 JSON 但因 maxTokens 截断导致缺少闭合括号，逐字段提取已生成的内容，绝不把半截 JSON 原样展示
        if (trimmed.contains("\"impactScore\"") || trimmed.contains("\"affectedScope\"") || trimmed.contains("\"mitigationSteps\"")) {
            Suggestion recovered = parseTruncatedJson(trimmed, modelName, rules, title, description, criticality);
            if (recovered != null) {
                return recovered;
            }
        }

        int score = LocalRuleEngine.evaluate(title, description, criticality, localRuleSupplier.get()).impactScore();
        String severity = mapSeverity(score, rules, null);
        return new Suggestion(
                truncate(modelName, 64),
                severity,
                score,
                LocalRuleEngine.PENDING,
                LocalRuleEngine.PENDING,
                truncate(trimmed, 2000)
        );
    }

    private Suggestion parseTruncatedJson(String raw, String modelName, List<Rule> rules,
                                          String title, String description, int criticality) {
        Integer score = null;
        Matcher sm = JSON_SCORE_FIELD.matcher(raw);
        if (sm.find()) {
            try {
                score = (int) Math.round(Double.parseDouble(sm.group(1)));
            } catch (NumberFormatException ignored) {
                score = null;
            }
        }
        String rawSeverity = null;
        Matcher lvm = JSON_SEVERITY_FIELD.matcher(raw);
        if (lvm.find()) {
            rawSeverity = lvm.group(1).toUpperCase();
        }
        if (score == null) {
            score = midpointBySeverity(rawSeverity, rules);
        }
        if (score == null) {
            score = LocalRuleEngine.evaluate(title, description, criticality, localRuleSupplier.get()).impactScore();
        }
        score = Math.max(0, Math.min(100, score));
        String severity = mapSeverity(score, rules, rawSeverity);

        String scope = fallbackText(extractJsonFieldLenient(raw, "affectedScope", 1000));
        String cause = fallbackText(extractJsonFieldLenient(raw, "rootCauseGuess", 1000));
        String steps = fallbackText(extractJsonFieldLenient(raw, "mitigationSteps", 2000));
        return new Suggestion(truncate(modelName, 64), severity, score, scope, cause, steps);
    }

    private static String extractJsonFieldLenient(String raw, String field, int max) {
        String key = "\"" + field + "\"";
        int keyIdx = raw.indexOf(key);
        if (keyIdx < 0) return null;
        int colon = raw.indexOf(':', keyIdx + key.length());
        if (colon < 0) return null;
        int pos = colon + 1;
        while (pos < raw.length() && Character.isWhitespace(raw.charAt(pos))) pos++;
        if (pos >= raw.length()) return null;

        char first = raw.charAt(pos);
        if (first == '"') {
            String val = readJsonStringToken(raw, pos);
            return val == null || val.isBlank() ? null : truncate(val.strip(), max);
        }
        if (first == '[') {
            List<String> items = new ArrayList<>();
            int i = pos + 1;
            while (i < raw.length()) {
                while (i < raw.length() && (Character.isWhitespace(raw.charAt(i)) || raw.charAt(i) == ',')) i++;
                if (i >= raw.length() || raw.charAt(i) == ']') break;
                if (raw.charAt(i) == '"') {
                    StringBuilder sb = new StringBuilder();
                    int next = scanJsonString(raw, i, sb);
                    String item = sb.toString().strip();
                    if (!item.isEmpty()) items.add(item);
                    i = next;
                } else {
                    break;
                }
            }
            if (items.isEmpty()) return null;
            return truncate(formatAsMarkdownList(items), max);
        }
        return null;
    }

    private static String readJsonStringToken(String raw, int openQuoteIdx) {
        StringBuilder sb = new StringBuilder();
        scanJsonString(raw, openQuoteIdx, sb);
        return sb.toString();
    }

    /** 从 openQuoteIdx 的双引号开始扫描 JSON 字符串（即使末尾因截断缺少闭合引号也能安全读完已生成字符）。 */
    private static int scanJsonString(String raw, int openQuoteIdx, StringBuilder out) {
        int i = openQuoteIdx + 1;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(i + 1);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case '"', '\\', '/' -> out.append(next);
                    default -> out.append(next);
                }
                i += 2;
            } else if (c == '"') {
                return i + 1;
            } else {
                out.append(c);
                i++;
            }
        }
        return i;
    }

    private static String readTextOrList(JsonNode child, int max) {
        if (child == null || child.isMissingNode() || child.isNull()) return null;
        if (child.isArray()) {
            List<String> items = new ArrayList<>();
            for (JsonNode elem : child) {
                String s = elem.isTextual() ? elem.textValue() : elem.toString();
                if (s != null && !s.isBlank()) items.add(s.strip());
            }
            return items.isEmpty() ? null : truncate(formatAsMarkdownList(items), max);
        }
        String value = child.isTextual() ? child.textValue() : child.toString();
        if (value == null || value.isBlank()) return null;
        return truncate(value.strip(), max);
    }

    private static String formatAsMarkdownList(List<String> items) {
        if (items.size() == 1) return items.getFirst();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(i + 1).append(". ").append(items.get(i));
        }
        return sb.toString();
    }

    private JsonNode tryExtractJsonObject(String text) {
        try {
            JsonNode direct = json.readTree(text);
            if (direct.isObject()) return direct;
        } catch (Exception ignored) {
            // 尝试从围栏或自然语言前后文中提取首个 JSON 对象
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            try {
                JsonNode extracted = json.readTree(text.substring(start, end + 1));
                if (extracted.isObject()) return extracted;
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private static Integer readScore(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isNumber()) return (int) Math.round(node.asDouble());
        if (node.isTextual()) {
            try {
                return (int) Math.round(Double.parseDouble(node.textValue().strip()));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static Integer midpointBySeverity(String severity, List<Rule> rules) {
        if (severity == null || rules == null) return null;
        for (Rule r : rules) {
            if (r.severityCode().name().equalsIgnoreCase(severity)) {
                return (r.scoreMin() + r.scoreMax()) / 2;
            }
        }
        return null;
    }

    private static String mapSeverity(int score, List<Rule> rules, String hint) {
        if (rules != null) {
            for (Rule r : rules) {
                if (score >= r.scoreMin() && score <= r.scoreMax()) {
                    return r.severityCode().name();
                }
            }
            if (hint != null) {
                for (Rule r : rules) {
                    if (r.severityCode().name().equalsIgnoreCase(hint)) {
                        return r.severityCode().name();
                    }
                }
            }
        }
        return "P3";
    }

    private static String readOptionalText(JsonNode node, String field, int max) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) return null;
        String value = child.isTextual() ? child.textValue() : child.toString();
        if (value == null || value.isBlank()) return null;
        return truncate(value.strip(), max);
    }

    private static String fallbackText(String value) {
        return value == null || value.isBlank() ? LocalRuleEngine.PENDING : value;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String sanitizeError(Throwable ex) {
        if (ex == null) return "未知错误";
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String raw = root.getMessage();
        String cls = root.getClass().getSimpleName();
        if (raw == null || raw.isBlank()) {
            return cls;
        }
        String masked = SECRET_IN_LOG.matcher(raw).replaceAll("[REDACTED]");
        return cls + ": " + truncate(masked.replaceAll("\\s+", " ").strip(), 180);
    }
}
