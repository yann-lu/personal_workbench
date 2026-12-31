package com.personalworkbench.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.config.LearningAiProperties;
import com.personalworkbench.config.SchemaMigrator;
import com.personalworkbench.dto.req.LearningPlanGenerateRequest;
import com.personalworkbench.dto.req.LearningPlanSaveRequest;
import com.personalworkbench.dto.req.LearningPlanStepInput;
import com.personalworkbench.dto.resp.LearningPlanResponse;
import com.personalworkbench.dto.resp.LearningPlanStepResponse;
import com.personalworkbench.mapper.LearningPlanMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 一句话学习计划：预览不落库、确认后保存、步骤真实推进，且不触碰其他业务表。
 *
 * @author luyan
 */
class LearningPlanServiceTest {
    private Path database;
    private JdbcTemplate jdbc;
    private LearningPlanMapper mapper;
    private StubGateway gateway;
    private LearningPlanService service;

    @BeforeEach
    void setUp() throws IOException {
        database = Files.createTempFile("workbench-learning-plan-test-", ".db");
        SingleConnectionDataSource dataSource =
                new SingleConnectionDataSource("jdbc:sqlite:" + database, true);
        jdbc = new JdbcTemplate(dataSource);
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
        new SchemaMigrator(jdbc, new ObjectMapper()).run();
        jdbc.update("INSERT INTO learning_track (name, summary, task_id, local_ref, next_step)"
                + " VALUES (?, ?, ?, ?, ?)", "旧学习进度样本", "旧任务派生", 1001L, "notes/sample.md", "继续旧步骤");
        jdbc.update("INSERT INTO project (name, color) VALUES (?, ?)", "旧项目样本", "#1f6654");
        jdbc.update("INSERT INTO task (project_id, title) VALUES (?, ?)", 1L, "旧任务样本");
        jdbc.update("INSERT INTO inbox_task (title, done) VALUES (?, 0)", "旧收件箱样本");
        mapper = new LearningPlanMapper(jdbc);
        gateway = new StubGateway(samplePreview());
        service = new LearningPlanService(mapper, gateway);
    }

    @AfterEach
    void tearDown() throws IOException {
        Files.deleteIfExists(database);
    }

    @Test
    void should_only_preview_on_generate_and_persist_after_confirm() {
        LearningPlanGenerateRequest input = new LearningPlanGenerateRequest(
                "我是 Java 后端，想每天用 20 分钟学习 Agent 评测", "Java 后端", 20);
        LearningPlanResponse preview = service.generate(input);

        assertEquals(List.of("定义评测目标", "编写评测用例", "运行并复盘"),
                preview.steps().stream().map(LearningPlanStepResponse::title).toList());
        assertNull(preview.id());
        assertEquals(input, gateway.lastRequest);
        assertTrue(mapper.listPlans().isEmpty());
        assertLegacyDataUntouched();

        LearningPlanSaveRequest save = new LearningPlanSaveRequest(
                "  Agent 评测 14 天入门  ",
                "我是 Java 后端，想每天用 20 分钟学习 Agent 评测",
                "每天 20 分钟，先理解指标再动手写用例。",
                "Java 后端",
                20,
                "stub-model",
                List.of(
                        new LearningPlanStepInput(" 定义评测目标 ", "列出 5 个指标和 3 条失败样例", "能用一句话说明每个指标"),
                        new LearningPlanStepInput("编写评测用例", "完成 10 条可复现用例", "用例含输入、期望与判定"),
                        new LearningPlanStepInput("运行并复盘", "跑通一轮并记录差异", "输出一份复盘记录")));
        LearningPlanResponse saved = service.save(save);

        assertNotNull(saved.id());
        assertEquals("Agent 评测 14 天入门", saved.title());
        assertEquals(0, saved.completedSteps());
        assertEquals(3, saved.totalSteps());
        assertEquals(List.of("定义评测目标", "编写评测用例", "运行并复盘"),
                saved.steps().stream().map(LearningPlanStepResponse::title).toList());
        assertEquals("列出 5 个指标和 3 条失败样例", saved.steps().get(0).action());
        assertEquals("能用一句话说明每个指标", saved.steps().get(0).acceptance());
        assertFalse(saved.steps().get(0).done());
        assertNotNull(saved.createdAt());
        assertEquals(1, service.list().size());
        assertLegacyDataUntouched();
        assertEquals(1, count("learning_plan"));
        assertEquals(3, count("learning_plan_step"));
    }

    @Test
    void should_track_real_completion_reopen_and_delete_without_touching_legacy_progress() {
        LearningPlanResponse saved = service.save(sampleSave());
        Long planId = saved.id();
        Long firstStep = saved.steps().get(0).id();
        Long secondStep = saved.steps().get(1).id();
        Long thirdStep = saved.steps().get(2).id();

        LearningPlanResponse afterFirst = service.completeStep(planId, firstStep);
        assertEquals(1, afterFirst.completedSteps());
        assertTrue(afterFirst.steps().get(0).done());
        assertNotNull(afterFirst.steps().get(0).completedAt());

        LearningPlanResponse afterSecond = service.completeStep(planId, secondStep);
        assertEquals(2, afterSecond.completedSteps());
        LearningPlanResponse completed = service.completeStep(planId, thirdStep);
        assertEquals(3, completed.completedSteps());
        assertTrue(completed.steps().stream().allMatch(LearningPlanStepResponse::done));

        LearningPlanResponse reopened = service.reopenStep(planId, secondStep);
        assertEquals(2, reopened.completedSteps());
        assertFalse(reopened.steps().get(1).done());
        assertNull(reopened.steps().get(1).completedAt());
        assertLegacyDataUntouched();

        service.delete(planId);
        assertTrue(service.list().isEmpty());
        BizException missing = assertThrows(BizException.class, () -> service.get(planId));
        assertEquals(404, missing.getHttpStatus());
        assertLegacyDataUntouched();
        assertEquals(1, count("learning_track"));
    }

    @Test
    void should_reject_invalid_plan_inputs_and_report_gateway_status_without_key() {
        LearningAiProperties properties = new LearningAiProperties();
        properties.setApiKey("sample-secret-key");
        assertFalse(properties.toString().contains("sample-secret-key"));

        gateway.configured = false;
        assertFalse(service.status().configured());
        assertEquals("stub-model", service.status().model());

        assertThrows(BizException.class, () -> service.generate(null));
        assertThrows(BizException.class,
                () -> service.generate(new LearningPlanGenerateRequest("  ", null, 20)));
        assertThrows(BizException.class,
                () -> service.generate(new LearningPlanGenerateRequest("目标", null, 4)));
        assertThrows(BizException.class, () -> service.save(new LearningPlanSaveRequest(
                "", "目标", null, null, 20, null, List.of(
                new LearningPlanStepInput("步骤", "做什么", "如何验收")))));
        assertThrows(BizException.class, () -> service.save(new LearningPlanSaveRequest(
                "标题", "目标", null, null, 20, null, List.of())));
        assertTrue(mapper.listPlans().isEmpty());
    }

    private static LearningPlanResponse samplePreview() {
        List<LearningPlanStepResponse> steps = List.of(
                new LearningPlanStepResponse(null, "定义评测目标", "列出 5 个指标和 3 条失败样例",
                        "能用一句话说明每个指标", false, null),
                new LearningPlanStepResponse(null, "编写评测用例", "完成 10 条可复现用例",
                        "用例含输入、期望与判定", false, null),
                new LearningPlanStepResponse(null, "运行并复盘", "跑通一轮并记录差异",
                        "输出一份复盘记录", false, null));
        return new LearningPlanResponse(null, "Agent 评测 14 天入门",
                "我是 Java 后端，想每天用 20 分钟学习 Agent 评测", "每天 20 分钟，由浅入深。",
                "Java 后端", 20, "stub-model", 0, 3, steps, null, null);
    }

    private static LearningPlanSaveRequest sampleSave() {
        return new LearningPlanSaveRequest(
                "Agent 评测 14 天入门",
                "我是 Java 后端，想每天用 20 分钟学习 Agent 评测",
                "每天 20 分钟，先理解指标再动手写用例。",
                "Java 后端",
                20,
                "stub-model",
                List.of(
                        new LearningPlanStepInput("定义评测目标", "列出 5 个指标和 3 条失败样例", "能用一句话说明每个指标"),
                        new LearningPlanStepInput("编写评测用例", "完成 10 条可复现用例", "用例含输入、期望与判定"),
                        new LearningPlanStepInput("运行并复盘", "跑通一轮并记录差异", "输出一份复盘记录")));
    }

    private int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    private void assertLegacyDataUntouched() {
        assertEquals(1, count("project"));
        assertEquals(1, count("task"));
        assertEquals(1, count("inbox_task"));
        assertEquals(1, count("learning_track"));
        assertEquals("继续旧步骤", jdbc.queryForObject(
                "SELECT next_step FROM learning_track WHERE name = ?", String.class, "旧学习进度样本"));
    }

    private static final class StubGateway extends LearningPlanAiGateway {
        private final LearningPlanResponse preview;
        private LearningPlanGenerateRequest lastRequest;
        private boolean configured = true;

        private StubGateway(LearningPlanResponse preview) {
            super(new LearningAiProperties(), new ObjectMapper());
            this.preview = preview;
        }

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public String model() {
            return "stub-model";
        }

        @Override
        public LearningPlanResponse generate(LearningPlanGenerateRequest request) {
            this.lastRequest = request;
            return preview;
        }
    }
}
