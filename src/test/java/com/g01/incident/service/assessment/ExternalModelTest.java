package com.g01.incident.service.assessment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g01.incident.common.enums.SeverityCode;
import com.g01.incident.foundation.CatalogService;
import com.g01.incident.foundation.LlmConfigService.RuntimeConfig;
import com.g01.incident.foundation.Models.Rule;
import com.g01.incident.service.rule.LocalRuleEngine;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Spring AI ExternalModel 链路测试：验证动态配置、HTTP/HTTPS 访问、自动重连、
 * 宽松 JSON/纯文本提取以及多轮上下文研判讨论。
 */
class ExternalModelTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<Rule> DEFAULT_RULES = List.of(
            new Rule(1, SeverityCode.P0, "灾难级", 85, 100, 4, "全局中断"),
            new Rule(2, SeverityCode.P1, "严重级", 65, 84, 8, "核心受损"),
            new Rule(3, SeverityCode.P2, "较重级", 40, 64, 24, "局部异常"),
            new Rule(4, SeverityCode.P3, "一般级", 0, 39, 72, "轻微异常")
    );

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private CatalogService mockCatalog() {
        CatalogService catalog = mock(CatalogService.class);
        when(catalog.rules(false)).thenReturn(DEFAULT_RULES);
        return catalog;
    }

    private RuntimeConfig config(String baseUrl, String key, String prompt) {
        return new RuntimeConfig(true, baseUrl, key, "demo-model", 0.3, 1024, 2000, 5000, prompt, "DATABASE");
    }

    private String startServer(int status, String body, AtomicReference<String> capturedReq) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            if (capturedReq != null) {
                capturedReq.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private String openAiEnvelope(String content) throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "id", "chatcmpl-test",
                "object", "chat.completion",
                "model", "demo-model",
                "choices", List.of(Map.of(
                        "index", 0,
                        "finish_reason", "stop",
                        "message", Map.of("role", "assistant", "content", content)
                ))
        ));
    }

    @Test
    @DisplayName("Spring AI 正常调用并应用自定义系统提示词")
    void parsesValidResponseViaSpringAi() throws Exception {
        AtomicReference<String> req = new AtomicReference<>();
        String content = """
                {"impactScore":78,"suggestedSeverity":"P1","affectedScope":"统一认证登录受阻","rootCauseGuess":"连接池耗尽","mitigationSteps":"扩容连接池"}
                """;
        String baseUrl = startServer(200, openAiEnvelope(content), req);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", "自定义角色：高校SRE专家"));

        ExternalModel.Suggestion s = model.suggest("登录失败", "师生无法登录", "统一认证", 5);
        assertNotNull(s);
        assertEquals("demo-model", s.model());
        assertEquals("P1", s.severity());
        assertEquals(78, s.score());
        assertTrue(req.get().contains("自定义角色：高校SRE专家"));
    }

    @Test
    @DisplayName("宽松解析 Markdown 包裹、分数自动截断与缺字段自动补全")
    void lenientlyHandlesMarkdownAndMissingFields() throws Exception {
        String content = """
                分析结果如下：
                ```json
                {"impactScore":120,"suggestedSeverity":"P2","affectedScope":"全校断网"}
                ```
                """;
        String baseUrl = startServer(200, openAiEnvelope(content), null);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        ExternalModel.Suggestion s = model.suggest("全校断网", "核心网络中断", "网络", 5);
        assertNotNull(s);
        assertEquals(100, s.score());
        assertEquals("P0", s.severity());
        assertEquals("全校断网", s.scope());
        assertEquals(LocalRuleEngine.PENDING, s.cause());
        assertEquals(LocalRuleEngine.PENDING, s.steps());
    }

    @Test
    @DisplayName("兼容非 JSON 纯文本模型输出")
    void acceptsPlainTextResponse() throws Exception {
        String baseUrl = startServer(200, openAiEnvelope("建议立即检查核心交换机链路与核心节点状态"), null);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        ExternalModel.Suggestion s = model.suggest("全校断网", "业务中断", "网络", 5);
        assertNotNull(s);
        assertEquals("P0", s.severity());
        assertEquals(100, s.score());
        assertTrue(s.steps().contains("核心交换机"));
    }

    @Test
    @DisplayName("模型 JSON 因 maxTokens 截断且含数组字段时，准确恢复评分/等级并将步骤转为 Markdown 列表")
    void recoversFromTruncatedJsonWithArrayMitigationSteps() throws Exception {
        String truncated = """
                {
                "impactScore": 44,
                "suggestedSeverity": "P2",
                "affectedScope": "教务系统成绩查询功能，可能影响部分学生/教师查看成绩",
                "rootCauseGuess": "待确认。常见原因包括成绩查询接口异常、数据库连接或网络异常。",
                "mitigationSteps": [
                "立即复现并确认影响范围：单用户、部分班级还是全校。",
                "检查成绩查询相关服务与接口状态、应用日志、数据库连接及慢查询，""";
        String baseUrl = startServer(200, openAiEnvelope(truncated), null);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        ExternalModel.Suggestion s = model.suggest("查不到成绩", "教务系统查成绩页面空白", "教务", 4);
        assertNotNull(s);
        assertEquals(44, s.score());
        assertEquals("P2", s.severity());
        assertTrue(s.scope().contains("教务系统成绩查询功能"));
        assertTrue(s.cause().contains("成绩查询接口异常"));
        assertTrue(s.steps().contains("1. 立即复现并确认影响范围"));
        assertTrue(s.steps().contains("2. 检查成绩查询相关服务与接口状态"));
        assertTrue(!s.steps().contains("\"impactScore\""));
    }

    @Test
    @DisplayName("完整 JSON 中 mitigationSteps 为数组时自动转为 Markdown 编号列表")
    void convertsJsonArrayMitigationStepsToMarkdownList() throws Exception {
        String content = """
                {"impactScore":70,"suggestedSeverity":"P1","affectedScope":"认证服务","rootCauseGuess":"连接池耗尽","mitigationSteps":["重启异常节点","扩容连接池上限"]}
                """;
        String baseUrl = startServer(200, openAiEnvelope(content), null);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        ExternalModel.Suggestion s = model.suggest("登录失败", "无法登录", "统一认证", 5);
        assertNotNull(s);
        assertEquals(70, s.score());
        assertEquals("P1", s.severity());
        assertEquals("1. 重启异常节点\n2. 扩容连接池上限", s.steps());
    }

    @Test
    @DisplayName("多轮讨论输出纯净 Markdown，自动提取末尾隐藏结构化评估块且不外露 JSON")
    void multiTurnDiscussionCarriesContextAndHistory() throws Exception {
        AtomicReference<String> req = new AtomicReference<>();
        String content = """
                ### 复核结论

                结合你核实的仅 2 号节点异常且备用节点接管正常，建议由 **P0** 下调至 **P2**。

                - **排查要点**：检查 2 号节点 JVM 内存与 GC 日志
                - **止血措施**：摘除节点流量并保留现场堆转储

                <!--ASSESSMENT_JSON-->{"impactScore":52,"suggestedSeverity":"P2","affectedScope":"仅 2 号节点少量会话受影响","rootCauseGuess":"单节点 JVM 内存泄漏","mitigationSteps":"摘除 2 号节点流量并抓取堆转储后重启"}<!--/ASSESSMENT_JSON-->
                """;
        String baseUrl = startServer(200, openAiEnvelope(content), req);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        List<ExternalModel.HistoryTurn> history = List.of(
                new ExternalModel.HistoryTurn("USER", "之前怀疑全校断网，我现在正在看核心交换机"),
                new ExternalModel.HistoryTurn("ASSISTANT", "请重点核实是全局中断还是单节点故障")
        );
        ExternalModel.DiscussionReply reply = model.discuss(
                "工单号：INC-001\n标题：统一认证异常",
                history,
                "已核实仅 2 号节点 CPU 飙高，其他节点和主库都正常",
                true,
                "统一认证异常",
                "部分师生反映登录超时",
                5
        );
        assertNotNull(reply);
        assertTrue(reply.reply().contains("### 复核结论"));
        assertTrue(reply.reply().contains("下调至 **P2**"));
        // 隐藏评估块绝不出现在用户可见 Markdown 中
        assertTrue(!reply.reply().contains("ASSESSMENT_JSON"));
        assertEquals("P2", reply.suggestion().severity());
        assertEquals(52, reply.suggestion().score());
        assertTrue(req.get().contains("INC-001"));
        assertTrue(req.get().contains("之前怀疑全校断网"));
        assertTrue(req.get().contains("仅 2 号节点 CPU 飙高"));
    }

    @Test
    @DisplayName("流式讨论实时输出 Markdown 增量，同时屏蔽末尾隐藏评估标记")
    void streamDiscussionEmitsCleanMarkdownAndExtractsAssessment() throws Exception {
        String sseBody = ""
                + "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"model\":\"demo-model\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"### 分析\\n\"}}]}\n\n"
                + "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"model\":\"demo-model\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"建议调整为 **P1**。\\n<!--ASSESSMENT\"}}]}\n\n"
                + "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"model\":\"demo-model\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"_JSON-->{\\\"impactScore\\\":72,\\\"suggestedSeverity\\\":\\\"P1\\\",\\\"affectedScope\\\":\\\"教务系统部分模块\\\",\\\"rootCauseGuess\\\":\\\"连接池满\\\",\\\"mitigationSteps\\\":\\\"扩容连接池\\\"}<!--/ASSESSMENT_JSON-->\"}}]}\n\n"
                + "data: [DONE]\n\n";

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] bytes = sseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        StringBuilder streamed = new StringBuilder();
        ExternalModel.DiscussionReply reply = model.discussStream(
                "工单号：INC-002",
                List.of(),
                "请帮我复核一下",
                true,
                "教务异常",
                "间歇性无法打开页面",
                4,
                streamed::append
        );
        assertNotNull(reply);
        assertTrue(streamed.toString().contains("### 分析"));
        assertTrue(streamed.toString().contains("**P1**"));
        assertTrue(!streamed.toString().contains("ASSESSMENT_JSON"));
        assertEquals("P1", reply.suggestion().severity());
        assertEquals(72, reply.suggestion().score());
    }

    @Test
    @DisplayName("瞬时 500 后允许自动重连并在恢复后成功返回")
    void retriesOnTransientServerError() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        String okBody = openAiEnvelope("{\"impactScore\":72,\"suggestedSeverity\":\"P1\",\"affectedScope\":\"范围\",\"rootCauseGuess\":\"根因\",\"mitigationSteps\":\"措施\"}");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            int n = calls.incrementAndGet();
            int code = n == 1 ? 500 : 200;
            byte[] bytes = (n == 1 ? "{\"error\":\"transient\"}" : okBody).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(baseUrl, "test-key", ""));

        ExternalModel.Suggestion s = model.suggest("登录失败", "描述", "统一认证", 5);
        assertNotNull(s);
        assertTrue(calls.get() >= 2);
        assertEquals("P1", s.severity());
    }

    @Test
    @DisplayName("未启用或未配置密钥时返回 null 走本地规则")
    void returnsNullWhenDisabledOrNotConfigured() {
        ExternalModel disabled = new ExternalModel(mockCatalog(), MAPPER,
                new RuntimeConfig(false, "http://api.example.com/v1", "k", "demo", 0.3, 1024, 2000, 5000, "", "DATABASE"));
        ExternalModel noKey = new ExternalModel(mockCatalog(), MAPPER, config("http://api.example.com/v1", "", ""));
        assertNull(disabled.suggest("异常", "描述", "教务", 3));
        assertNull(noKey.suggest("异常", "描述", "教务", 3));
    }

    @Test
    @DisplayName("模型连通性测试：成功返回耗时，失败脱敏错误信息且不泄露密钥")
    void testConnectionReportsLatencyAndRedactsSecrets() throws Exception {
        String okBase = startServer(200, openAiEnvelope("OK"), null);
        ExternalModel model = new ExternalModel(mockCatalog(), MAPPER, config(okBase, "sk-secret1234567890", ""));

        ExternalModel.ConnectionTestResult ok = model.testConnection(config(okBase, "sk-secret1234567890", ""));
        assertTrue(ok.ok());
        assertEquals("demo-model", ok.modelName());
        assertTrue(ok.message().contains("OK"));

        server.stop(0);
        String failBase = startServer(401, "{\"error\":\"Invalid key sk-secret1234567890\"}", null);
        ExternalModel.ConnectionTestResult fail = model.testConnection(config(failBase, "sk-secret1234567890", ""));
        assertTrue(!fail.ok());
        assertTrue(fail.message().contains("连接失败"));
        assertTrue(!fail.message().contains("sk-secret1234567890"));
    }
}
