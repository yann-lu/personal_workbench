package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.IssueRecordRequest;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.req.V2Requests;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V2 学习关联与 TraceBot 人工闭环测试，使用临时 SQLite，不访问外部服务。
 *
 * @author luyan
 */
@SpringBootTest
class V2ServiceTest {
    private static final Path DATABASE = temporaryDatabase();

    @Autowired
    private V2Service service;
    @Autowired
    private WorkbenchExtensionService extensionService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private JdbcTemplate jdbc;

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-v2-test-", ".db");
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建临时测试数据库", ex);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + DATABASE);
        registry.add("workbench.reminder.enabled", () -> "false");
    }

    @AfterAll
    static void cleanup() throws IOException {
        Files.deleteIfExists(DATABASE);
    }

    @Test
    void should_validate_tracebot_config_and_redact_preview_without_external_calls() {
        assertFalse(service.getTraceBotConfig().configured());
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("http://tracebot.example.test")));
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://user:secret@tracebot.example.test")));
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://localhost:8443/trace")));
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://127.0.0.1:8443/trace")));
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://[::1]:8443/trace")));
        var saved = service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://tracebot.example.test/workspace"));
        assertTrue(saved.configured());
        assertEquals("https://tracebot.example.test/workspace", saved.entryUrl());
        assertThrows(BizException.class, () -> service.saveTraceBotConfig(
                new V2Requests.TraceBotConfigRequest("https://localhost/trace")));
        assertEquals("https://tracebot.example.test/workspace", service.getTraceBotConfig().entryUrl());

        var issue = extensionService.createIssue(new IssueRecordRequest("会员卡样本脱敏问题", null,
                "sample-crm", "qa", "联系 user@example.test，IP 10.20.30.40，Bearer sample-token-123456",
                null, "查看 /Users/demo/private.log", null, null, "核对归属字段", "investigating", null, null));
        var preview = service.traceBotPreview(issue.id());
        assertTrue(preview.redacted());
        assertFalse(preview.summary().contains("user@example.test"));
        assertFalse(preview.summary().contains("10.20.30.40"));
        assertFalse(preview.summary().contains("sample-token-123456"));
        assertFalse(preview.summary().contains("/Users/demo"));
        assertTrue(preview.redactions().contains("邮箱"));
        extensionService.deleteIssue(issue.id());
        service.saveTraceBotConfig(new V2Requests.TraceBotConfigRequest(""));
        assertNull(service.getTraceBotConfig().entryUrl());
    }

    @Test
    void should_backfill_once_and_preserve_inputs_on_retry() {
        var issue = extensionService.createIssue(new IssueRecordRequest("回填样本问题", null, "sample-crm",
                "qa", "样本现象", "样本影响", "样本步骤", null, null, "继续核对", "investigating", null, null));
        String key = "sample-backfill-key-0001";
        var request = new V2Requests.TraceBotBackfillRequest(key, "脱敏摘要内容", "确认优惠归属成员维度",
                "trace://sample-session-1", "review", "跨集团优惠挂在成员维度，汇总按交易明细归属",
                "补充回归验证并核对汇总口径", true);
        var first = service.backfillIssue(issue.id(), request);
        assertFalse(first.duplicate());
        assertEquals("review", first.issue().issue().status());
        assertEquals("跨集团优惠挂在成员维度，汇总按交易明细归属", first.issue().issue().rootCause());
        assertEquals("补充回归验证并核对汇总口径", first.issue().issue().reviewAction());
        assertTrue(first.issue().timeline().stream().anyMatch(item ->
                item.kind().equals("tracebot") && item.content().contains("trace://sample-session-1")));
        assertTrue(first.issue().timeline().stream().anyMatch(item ->
                item.kind().equals("status") && item.content().contains("排查中 → 待跟进")));
        int timelineBefore = first.issue().timeline().size();

        var retry = service.backfillIssue(issue.id(), request);
        assertTrue(retry.duplicate());
        assertEquals(timelineBefore, retry.issue().timeline().size());
        assertEquals(1, service.listTraceRecords(issue.id()).size());
        assertThrows(BizException.class, () -> service.backfillIssue(issue.id(),
                new V2Requests.TraceBotBackfillRequest(key, "摘要", "另一个结论", null, "resolved",
                        null, null, true)));
        assertThrows(BizException.class, () -> service.backfillIssue(issue.id(),
                new V2Requests.TraceBotBackfillRequest("another-key-0002", "摘要", "未确认结论", null,
                        "review", null, null, false)));
        extensionService.deleteIssue(issue.id());
    }

    @Test
    void should_derive_learning_progress_from_linked_task_children() {
        var project = projectService.create(new Requests.ProjectCreateRequest("学习样本项目", null, null));
        var trackTask = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("样本学习轨道", null, null));
        var first = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("第 1 站", null, trackTask.getId()));
        var second = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("第 2 站", null, trackTask.getId()));
        var third = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("第 3 站", null, trackTask.getId()));
        Long statusFieldId = jdbc.queryForObject(
                "SELECT id FROM field WHERE project_id = ? AND is_builtin = 1 AND name = 'status'",
                Long.class, project.getId());
        taskService.patchField(first.getId(), statusFieldId, "o3");

        var created = service.createLearningTrack(new V2Requests.LearningTrackRequest(
                "样本学习", "只引用任务与不透明笔记标识", trackTask.getId(), null, "整理笔记"));
        assertEquals(3, created.totalSteps());
        assertEquals(1, created.completedSteps());
        assertEquals("第 2 站", created.derivedNextStep());
        assertNotNull(created.projectName());

        var updated = service.updateLearningTrack(created.id(), new V2Requests.LearningTrackRequest(
                "样本学习（更新）", "更新说明", trackTask.getId(),
                "11111111-1111-1111-1111-111111111111", "补充总结"));
        assertEquals("样本学习（更新）", updated.name());
        assertEquals("11111111-1111-1111-1111-111111111111", updated.localRef());

        assertThrows(BizException.class, () -> service.updateLearningTrack(created.id(),
                new V2Requests.LearningTrackRequest("样本学习", null, 999999L, null, null)));
        assertThrows(BizException.class, () -> service.createLearningTrack(
                new V2Requests.LearningTrackRequest("非法笔记", null, trackTask.getId(),
                        "not-a-uuid", null)));
        service.deleteLearningTrack(created.id());
        assertThrows(BizException.class, () -> service.getLearningTrack(created.id()));
        jdbc.update("UPDATE task SET deleted = 1 WHERE project_id = ?", project.getId());
        jdbc.update("UPDATE project SET deleted = 1 WHERE id = ?", project.getId());
        // 保持测试上下文干净：未完成的子任务仍属于已逻辑删除项目，不影响其他用例
        assertNotNull(second);
        assertNotNull(third);
    }
}
