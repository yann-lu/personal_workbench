package com.personalworkbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.config.LearningAiProperties;
import com.personalworkbench.dto.req.LearningPlanGenerateRequest;
import com.personalworkbench.dto.resp.LearningPlanResponse;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 学习模型网关：真实 HTTP 调用仅发送用户输入，解析模型 JSON 并明确映射失败。
 *
 * @author luyan
 */
class LearningPlanAiGatewayTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void should_call_openai_compatible_gateway_with_only_user_input_and_parse_plan() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        String content = """
                ```json
                {"title":"Agent 评测入门","summary":"每天 20 分钟",
                 "steps":[
                   {"title":"理解指标","action":"列出 3 个指标","acceptance":"能说明指标含义"},
                   {"title":"写用例","action":"完成 5 条用例","acceptance":"每条可复现"},
                   {"title":"跑评测","action":"执行一轮并记录","acceptance":"产出复盘记录"}
                 ]}
                ```
                """;
        ObjectMapper objectMapper = new ObjectMapper();
        String modelJson = objectMapper.writeValueAsString(java.util.Map.of(
                "choices", java.util.List.of(java.util.Map.of(
                        "message", java.util.Map.of("content", content)))));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, modelJson);
        });
        server.start();

        LearningAiProperties properties = properties(server.getAddress().getPort(), "sample-secret-key");
        LearningPlanAiGateway gateway = new LearningPlanAiGateway(properties, objectMapper);
        LearningPlanResponse plan = gateway.generate(new LearningPlanGenerateRequest(
                "我是 Java 后端，想每天用 20 分钟学习 Agent 评测", "Java 后端", 20));

        assertEquals("Agent 评测入门", plan.title());
        assertEquals(3, plan.steps().size());
        assertEquals("理解指标", plan.steps().get(0).title());
        assertEquals("列出 3 个指标", plan.steps().get(0).action());
        assertEquals("能说明指标含义", plan.steps().get(0).acceptance());
        assertEquals("test-model", plan.model());
        assertEquals(20, plan.dailyMinutes());
        assertEquals("Bearer sample-secret-key", authorization.get());

        JsonNode sent = objectMapper.readTree(requestBody.get());
        assertEquals("test-model", sent.path("model").asText());
        assertTrue(sent.path("messages").path(1).path("content").asText().contains("学习目标：我是 Java 后端"));
        assertTrue(sent.path("messages").path(1).path("content").asText().contains("当前基础：Java 后端"));
        assertTrue(sent.path("messages").path(1).path("content").asText().contains("20 分钟"));
        assertFalse(requestBody.get().contains("sample-secret-key"));
        assertFalse(requestBody.get().contains("inbox_task"));
    }

    @Test
    void should_fail_clearly_on_unauthorized_and_unparseable_model_output() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String path = exchange.getRequestURI().getPath();
            if ("/bad/v1/chat/completions".equals(path)) {
                respond(exchange, 200, "{\"choices\":[{\"message\":{\"content\":\"不是 JSON\"}}]}");
            } else if ("/v1/chat/completions".equals(path)) {
                respond(exchange, 401, "{\"error\":\"denied\"}");
            } else {
                respond(exchange, 404, "{\"error\":\"not found\"}");
            }
        });
        server.start();
        ObjectMapper objectMapper = new ObjectMapper();
        int port = server.getAddress().getPort();
        LearningPlanGenerateRequest input = new LearningPlanGenerateRequest("目标", null, null);

        LearningPlanAiGateway unauthorized = new LearningPlanAiGateway(
                properties(port, ""), objectMapper);
        BizException denied = assertThrows(BizException.class, () -> unauthorized.generate(input));
        assertEquals(502, denied.getHttpStatus());
        assertTrue(denied.getMessage().contains("权限"));
        assertTrue(denied.getMessage().contains("你的输入已保留"));

        LearningAiProperties badProperties = properties(port, "");
        badProperties.setBaseUrl("http://127.0.0.1:" + port + "/bad/v1");
        LearningPlanAiGateway badOutput = new LearningPlanAiGateway(badProperties, objectMapper);
        BizException malformed = assertThrows(BizException.class, () -> badOutput.generate(input));
        assertEquals(502, malformed.getHttpStatus());
        assertTrue(malformed.getMessage().contains("无法解析"));
        assertTrue(malformed.getMessage().contains("手动建计划"));
        assertFalse(badOutput.isConfigured() && badProperties.getBaseUrl().contains(" "));
    }

    @Test
    void should_report_unconfigured_when_base_url_or_model_missing() {
        LearningAiProperties properties = new LearningAiProperties();
        LearningPlanAiGateway unconfigured =
                new LearningPlanAiGateway(properties, new ObjectMapper());
        assertFalse(unconfigured.isConfigured());
        assertThrows(BizException.class, () -> unconfigured.generate(
                new LearningPlanGenerateRequest("目标", null, null)));

        properties.setBaseUrl("file:///tmp/model");
        LearningPlanAiGateway gateway = new LearningPlanAiGateway(properties, new ObjectMapper());
        assertFalse(gateway.isConfigured());
        BizException error = assertThrows(BizException.class, () -> gateway.generate(
                new LearningPlanGenerateRequest("目标", null, null)));
        assertEquals(503, error.getHttpStatus());
        assertTrue(error.getMessage().contains("手动建计划"));
    }

    private static LearningAiProperties properties(int port, String apiKey) {
        LearningAiProperties properties = new LearningAiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + port + "/v1");
        properties.setModel("test-model");
        properties.setApiKey(apiKey);
        properties.setTimeoutSeconds(10);
        return properties;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
