package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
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
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 无项目独立任务：复用收件箱、兼容旧数据、完成撤销、改期与关联项目。
 *
 * @author luyan
 */
@SpringBootTest
class StandaloneTaskServiceTest {
    private static final Path DATABASE = temporaryDatabase();

    @Autowired
    private StandaloneTaskService standaloneTaskService;
    @Autowired
    private InboxService inboxService;
    @Autowired
    private TodayService todayService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private JdbcTemplate jdbc;

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-standalone-test-", ".db");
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
    void should_keep_legacy_inbox_data_and_persist_standalone_task_lifecycle() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        String yesterday = today.minusDays(1).toString();
        var legacy = inboxService.create("旧收件箱记录");
        assertTrue(inboxService.list().stream().anyMatch(item -> item.id().equals(legacy.id())));

        var created = standaloneTaskService.create(new Requests.StandaloneTaskRequest(
                "无项目跟进事项", null, "followup"));
        assertEquals(today.toString(), created.scheduledDate());
        assertEquals("followup", created.category());
        assertFalse(created.completed());
        assertFalse(inboxService.list().stream().anyMatch(item -> item.id().equals(created.id())));
        assertTrue(todayService.today().standaloneToday().stream().anyMatch(item -> item.id().equals(created.id())));

        var completed = standaloneTaskService.complete(created.id());
        assertTrue(completed.completed());
        assertTrue(todayService.today().standaloneToday().stream().noneMatch(item -> item.id().equals(created.id())));
        assertTrue(todayService.today().standaloneCompleted().stream().anyMatch(item -> item.id().equals(created.id())));
        assertEquals(created.id(), standaloneTaskService.complete(created.id()).id());

        var reopened = standaloneTaskService.reopen(created.id());
        assertFalse(reopened.completed());
        assertTrue(todayService.today().standaloneToday().stream().anyMatch(item -> item.id().equals(created.id())));

        standaloneTaskService.update(created.id(),
                new Requests.StandaloneTaskRequest("已改期的独立任务", yesterday, "test"));
        assertEquals(firstId(todayService.today().standaloneOverdue()), created.id());

        standaloneTaskService.update(created.id(),
                new Requests.StandaloneTaskRequest("放回收件箱", null, null));
        assertTrue(inboxService.list().stream().anyMatch(item -> item.id().equals(created.id())));
        assertTrue(todayService.today().standaloneOverdue().stream().noneMatch(item -> item.id().equals(created.id())));

        var future = standaloneTaskService.create(new Requests.StandaloneTaskRequest(
                "明天再做", today.plusDays(1).toString(), "temp"));
        assertTrue(todayService.today().standaloneUpcoming().stream().anyMatch(item -> item.id().equals(future.id())));
        assertEquals(future.id(), todayService.today().standaloneUpcoming().get(0).id());

        standaloneTaskService.complete(future.id());
        assertTrue(standaloneTaskService.update(future.id(),
                new Requests.StandaloneTaskRequest("完成后编辑", today.toString(), null)).completed());
        assertThrows(BizException.class, () -> standaloneTaskService.create(
                new Requests.StandaloneTaskRequest("错误日期", "2026-02-30", null)));
        assertThrows(BizException.class, () -> standaloneTaskService.create(
                new Requests.StandaloneTaskRequest("错误分类", today.toString(), "unknown")));

        int legacyCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inbox_task WHERE id = ? AND scheduled_date IS NULL AND completed_at IS NULL",
                Integer.class, legacy.id());
        assertEquals(1, legacyCount);
    }

    @Test
    void should_convert_to_real_project_task_without_duplicate_and_preserve_schedule() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        var project = projectService.create(new Requests.ProjectCreateRequest("独立任务转项目样本", null, "teal"));
        var created = standaloneTaskService.create(new Requests.StandaloneTaskRequest(
                "待关联项目的独立任务", today.toString(), "temp"));

        var converted = standaloneTaskService.convert(created.id(), project.getId());
        assertEquals(project.getId(), converted.projectId());
        assertTrue(converted.taskId() > 0);
        var projectToday = todayService.today();
        assertTrue(projectToday.today().stream().anyMatch(item -> item.id().equals(converted.taskId())));
        assertTrue(projectToday.standaloneToday().stream().noneMatch(item -> item.id().equals(created.id())));
        assertThrows(BizException.class, () -> standaloneTaskService.convert(created.id(), project.getId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM task WHERE project_id = ? AND title = ? AND deleted = 0",
                Integer.class, project.getId(), created.title()));

        TaskRowSnapshot row = jdbc.queryForObject("""
                SELECT fv.value_date
                FROM task t
                JOIN field f ON f.project_id = t.project_id AND f.is_builtin = 1 AND f.name = 'due_date'
                JOIN task_field_value fv ON fv.task_id = t.id AND fv.field_id = f.id
                WHERE t.id = ?
                """, (rs, n) -> new TaskRowSnapshot(rs.getString("value_date")), converted.taskId());
        assertTrue(row.dueDate().startsWith(today.toString()));

        var legacy = inboxService.create("收件箱转项目样本");
        Long taskId = inboxService.convert(legacy.id(), project.getId());
        assertTrue(taskId > 0);
        assertThrows(BizException.class, () -> inboxService.convert(legacy.id(), project.getId()));

        jdbc.update("UPDATE task SET deleted = 1 WHERE project_id = ?", project.getId());
        jdbc.update("UPDATE project SET deleted = 1 WHERE id = ?", project.getId());
    }

    @Test
    void should_show_only_today_due_project_tasks_in_completed_section() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        var project = projectService.create(new Requests.ProjectCreateRequest("今日完成口径样本", null, "teal"));
        var noDue = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("今天完成但无截止日期", null, null));
        var dueToday = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("今天到期且已完成", null, null));
        var dueTomorrow = taskService.createTask(project.getId(),
                new Requests.TaskCreateRequest("明天到期但今天提前完成", null, null));
        Long statusFieldId = jdbc.queryForObject(
                "SELECT id FROM field WHERE project_id = ? AND is_builtin = 1 AND name = 'status'",
                Long.class, project.getId());
        Long dueFieldId = jdbc.queryForObject(
                "SELECT id FROM field WHERE project_id = ? AND is_builtin = 1 AND name = 'due_date'",
                Long.class, project.getId());
        taskService.patchField(noDue.getId(), statusFieldId, "o3");
        taskService.patchField(dueToday.getId(), dueFieldId, today.toString());
        taskService.patchField(dueToday.getId(), statusFieldId, "o3");
        taskService.patchField(dueTomorrow.getId(), dueFieldId, today.plusDays(1).toString());
        taskService.patchField(dueTomorrow.getId(), statusFieldId, "o3");

        var completed = todayService.today().completedProject();
        assertTrue(completed.stream().anyMatch(item -> item.id().equals(dueToday.getId())));
        assertFalse(completed.stream().anyMatch(item -> item.id().equals(noDue.getId())));
        assertFalse(completed.stream().anyMatch(item -> item.id().equals(dueTomorrow.getId())));

        jdbc.update("UPDATE task SET deleted = 1 WHERE project_id = ?", project.getId());
        jdbc.update("UPDATE project SET deleted = 1 WHERE id = ?", project.getId());
    }

    private Long firstId(List<com.personalworkbench.dto.resp.Responses.StandaloneTaskVO> items) {
        return items.get(0).id();
    }

    private record TaskRowSnapshot(String dueDate) {
    }
}
