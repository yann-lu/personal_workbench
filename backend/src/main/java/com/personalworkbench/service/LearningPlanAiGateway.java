package com.personalworkbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.personalworkbench.common.BizException;
import com.personalworkbench.config.LearningAiProperties;
import com.personalworkbench.dto.req.LearningPlanGenerateRequest;
import com.personalworkbench.dto.resp.LearningPlanResponse;
import com.personalworkbench.dto.resp.LearningPlanStepResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 本机 OpenAI-compatible 学习模型网关客户端。
 *
 * <p>只把用户主动填写的一句目标与选填条件发给模型，不查询工作台数据库，
 * 不读取上传或本地私有资料，也不记录请求正文与密钥。
 *
 * @author luyan
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LearningPlanAiGateway {
    private static final String SYSTEM_PROMPT = """
            你是个人学习规划助手。只输出一个严格 JSON 对象，不要 Markdown 代码块或额外说明。
            JSON 格式：
            {"title":"简短计划标题","summary":"一句话说明","steps":[{"title":"步骤标题","action":"具体做什么","acceptance":"如何验收"}]}
            要求：
            1. 只依据本次提供的学习目标、基础和每日时间；不假设未提供的个人背景，不编造链接或资料。
            2. 生成 3 到 5 个有先后顺序、可在一个学习周期内推进的步骤。
            3. 每一步的 action 要具体可执行，acceptance 要能通过产出或行为判断是否完成。
            4. 总共不超过 900 字，语言与用户输入一致。
            """;
    private static final int MAX_OUTPUT_TOKENS = 1400;
    private static final int MIN_MODEL_STEPS = 3;
    private static final int MAX_MODEL_STEPS = 6;

    private final LearningAiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public boolean isConfigured() {
        return validHttpBase(properties.getBaseUrl()) && properties.getModel() != null
                && !properties.getModel().isBlank() && properties.getTimeoutSeconds() >= 5;
    }

    public String model() {
        return properties.getModel() == null ? "" : properties.getModel().trim();
    }

    public LearningPlanResponse generate(LearningPlanGenerateRequest request) {
        if (!isConfigured()) {
            throw new BizException(503,
                    "未配置本机学习模型网关；请设置 WORKBENCH_LEARNING_AI_BASE_URL 与 WORKBENCH_LEARNING_AI_MODEL，"
                            + "或直接手动建计划");
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model());
        body.put("stream", false);
        body.put("temperature", 0.35);
        body.put("max_tokens", MAX_OUTPUT_TOKENS);
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", SYSTEM_PROMPT);
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        user.put("content", userContent(request));

        String endpoint = endpoint(properties.getBaseUrl());
        final HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        } catch (IllegalArgumentException | IOException ex) {
            throw new BizException(503, "本机学习模型网关配置无效，请检查 WORKBENCH_LEARNING_AI_BASE_URL");
        }
        String apiKey = properties.getApiKey() == null ? "" : properties.getApiKey().trim();
        if (!apiKey.isEmpty()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException ex) {
            throw new BizException(504, "本机模型生成超时，请重试或直接手动建计划；你的输入已保留");
        } catch (ConnectException ex) {
            throw new BizException(503, "无法连接本机学习模型网关，请确认本机模型服务已启动；你的输入已保留");
        } catch (IOException ex) {
            throw new BizException(503, "本机学习模型网关暂时不可用，请稍后重试或直接手动建计划；你的输入已保留");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(503, "本机模型生成已中断，请重试或直接手动建计划；你的输入已保留");
        }
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new BizException(502, "本机学习模型网关拒绝请求（HTTP " + response.statusCode()
                    + "），请检查本机模型权限；你的输入已保留");
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("学习模型网关返回非成功状态：{}", response.statusCode());
            throw new BizException(502, "本机学习模型网关返回错误（HTTP " + response.statusCode()
                    + "），请稍后重试或手动建计划；你的输入已保留");
        }
        return parseResponse(response.body(), request);
    }

    private LearningPlanResponse parseResponse(String rawBody, LearningPlanGenerateRequest request) {
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
            String content = contentNode.isTextual() ? contentNode.asText() : "";
            JsonNode plan = parsePlanJson(content);
            String title = requiredText(plan.path("title"), 120);
            String summary = optionalText(plan.path("summary"), 500);
            JsonNode stepsNode = plan.path("steps");
            if (!stepsNode.isArray() || stepsNode.size() < MIN_MODEL_STEPS
                    || stepsNode.size() > MAX_MODEL_STEPS) {
                throw invalidOutput();
            }
            List<LearningPlanStepResponse> steps = new ArrayList<>();
            for (JsonNode step : stepsNode) {
                steps.add(new LearningPlanStepResponse(null,
                        requiredText(step.path("title"), 120),
                        requiredText(step.path("action"), 1000),
                        requiredText(step.path("acceptance"), 600),
                        false,
                        null));
            }
            return new LearningPlanResponse(null, title, request.goal().trim(), summary,
                    optionalTextValue(request.base()), request.dailyMinutes(), model(),
                    0, steps.size(), steps, null, null);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("学习模型响应无法解析，响应长度={}", rawBody == null ? 0 : rawBody.length());
            throw invalidOutput();
        }
    }

    private JsonNode parsePlanJson(String content) throws IOException {
        if (content == null || content.isBlank()) {
            throw invalidOutput();
        }
        String text = content.trim();
        if (text.startsWith("```")) {
            int firstBreak = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstBreak >= 0 && lastFence > firstBreak) {
                text = text.substring(firstBreak + 1, lastFence).trim();
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw invalidOutput();
        }
        return objectMapper.readTree(text.substring(start, end + 1));
    }

    private static String requiredText(JsonNode node, int max) {
        String value = node.isTextual() ? node.asText().trim() : "";
        if (value.isEmpty() || value.length() > max) {
            throw invalidOutput();
        }
        return value;
    }

    private static String optionalText(JsonNode node, int max) {
        if (!node.isTextual()) {
            return null;
        }
        String value = node.asText().trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > max) {
            throw invalidOutput();
        }
        return value;
    }

    private static String optionalTextValue(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String userContent(LearningPlanGenerateRequest request) {
        StringBuilder content = new StringBuilder("学习目标：").append(request.goal().trim());
        if (request.base() != null && !request.base().isBlank()) {
            content.append("\n当前基础：").append(request.base().trim());
        }
        if (request.dailyMinutes() != null) {
            content.append("\n每天可学习时间：").append(request.dailyMinutes()).append(" 分钟");
        }
        return content.toString();
    }

    private static boolean validHttpBase(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(baseUrl.trim());
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String endpoint(String baseUrl) {
        String value = baseUrl.trim().replaceAll("/+$", "");
        return value.endsWith("/chat/completions") ? value : value + "/chat/completions";
    }

    private static BizException invalidOutput() {
        return new BizException(502, "模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留");
    }
}
