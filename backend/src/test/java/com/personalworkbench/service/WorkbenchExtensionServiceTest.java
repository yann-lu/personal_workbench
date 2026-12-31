package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.IssueRecordRequest;
import com.personalworkbench.dto.req.RequirementRequest;
import com.personalworkbench.dto.req.ResourceLinkRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author luyan
 * @classname WorkbenchExtensionServiceTest
 * @description 使用临时 SQLite 验证问题、资源及云端搜索
 * @since 2026-12-19
 */
@SpringBootTest
class WorkbenchExtensionServiceTest {
    private static final Path DATABASE = temporaryDatabase();

    @Autowired
    private WorkbenchExtensionService service;

    @Autowired
    private JdbcTemplate jdbc;

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-extension-test-", ".db");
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
    void should_allow_unresolved_issue_and_search_then_delete() {
        var created = service.createIssue(new IssueRecordRequest("临时样本问题", null, "sample-system", "qa",
                "临时样本现象", null, null, null, null, "继续排查", "investigating", null, null));
        assertEquals("investigating", created.status());
        assertEquals(null, created.rootCause());
        assertTrue(Math.abs(Duration.between(created.updatedAt(), LocalDateTime.now(FieldValueCodec.ZONE))
                .toSeconds()) < 60);
        assertTrue(service.search("临时样本").stream().anyMatch(hit -> hit.source().equals("issue")));
        service.deleteIssue(created.id());
        assertFalse(service.search("临时样本").stream().anyMatch(hit -> hit.source().equals("issue")));
    }

    @Test
    void should_save_text_and_url_resources_and_keep_search_compatible() {
        assertThrows(BizException.class, () -> service.createResource(
                new ResourceLinkRequest("空资源", "   ", null, null, null, null)));

        var text = service.createResource(new ResourceLinkRequest("文本资源样本令牌", "Bearer sample-token-value",
                "接口调试凭证", "令牌", "文本资源样本", null));
        assertEquals("Bearer sample-token-value", text.url());
        assertTrue(Math.abs(Duration.between(text.updatedAt(), LocalDateTime.now(FieldValueCodec.ZONE))
                .toSeconds()) < 60);
        assertTrue(service.search("文本资源样本").stream().anyMatch(hit -> hit.source().equals("resource")));
        assertFalse(service.search("sample-token-value").stream().anyMatch(hit -> hit.source().equals("resource")));

        var http = service.createResource(new ResourceLinkRequest("HTTP 资源样本", "http://example.com/tool",
                "内部工具", "工具", "文本资源样本", null));
        assertEquals("http://example.com/tool", http.url());

        var https = service.createResource(new ResourceLinkRequest("HTTPS 资源样本", "https://example.com/docs",
                "样本说明", "文档", "文本资源样本", null));
        assertEquals("https://example.com/docs", https.url());

        var updated = service.updateResource(text.id(), new ResourceLinkRequest("文本资源样本令牌",
                "https://example.com/updated", "已改为链接", "令牌", "文本资源样本", null));
        assertEquals("https://example.com/updated", updated.url());

        String now = LocalDateTime.now(FieldValueCodec.ZONE).toString();
        jdbc.update("INSERT INTO resource_link (name, url, description, category, tags, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                "旧版资源样本", "https://legacy.example.com/doc", "旧数据", "文档", "文本资源样本", now, now);
        Long legacyId = jdbc.queryForObject("SELECT id FROM resource_link WHERE name = ? ORDER BY id DESC LIMIT 1",
                Long.class, "旧版资源样本");
        var legacy = service.getResource(legacyId);
        assertEquals("https://legacy.example.com/doc", legacy.url());

        service.deleteResource(text.id());
        service.deleteResource(http.id());
        service.deleteResource(https.id());
        service.deleteResource(legacyId);
        assertFalse(service.search("文本资源样本").stream().anyMatch(hit -> hit.source().equals("resource")));
    }

    @Test
    void should_create_requirement_on_existing_task_and_keep_template_content() {
        jdbc.update("INSERT INTO project (name) VALUES (?)", "临时项目");
        Long projectId = jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
        var created = service.createRequirement(new RequirementRequest(projectId, "临时需求任务",
                "背景样本", "目标样本", "验收样本", "下一步样本", null, null, null));
        assertEquals(projectId, created.projectId());
        assertEquals("下一步样本", created.nextStep());
        assertTrue(Math.abs(Duration.between(created.updatedAt(), LocalDateTime.now(FieldValueCodec.ZONE))
                .toSeconds()) < 60);
        assertTrue(jdbc.queryForObject("SELECT markdown FROM task_content WHERE task_id = ?", String.class,
                created.taskId()).contains("## 验收条件\n验收样本"));
        assertTrue(service.search("临时需求").stream().anyMatch(hit -> hit.source().equals("task")));
    }

    @Test
    void should_filter_issue_by_system_status_and_occurrence_date() {
        LocalDate day = LocalDate.of(2026, 12, 19);
        var created = service.createIssue(new IssueRecordRequest("日期筛选样本", day.atTime(10, 30),
                "calendar-system", "qa", "样本现象", null, null, null, null, null,
                "investigating", null, null));
        assertTrue(service.listIssues("calendar-system", "investigating", day, day, null)
                .stream().anyMatch(item -> item.id().equals(created.id())));
        assertFalse(service.listIssues("calendar-system", "investigating", day.plusDays(1),
                day.plusDays(1), null).stream().anyMatch(item -> item.id().equals(created.id())));
        assertThrows(BizException.class, () -> service.listIssues(null, "unknown", null, null, null));
    }

    @Test
    void should_page_issues_without_breaking_filters() {
        var first = service.createIssue(new IssueRecordRequest("分页样本 A", null, "page-system", "qa",
                null, null, null, null, null, null, "investigating", null, null));
        var second = service.createIssue(new IssueRecordRequest("分页样本 B", null, "page-system", "qa",
                null, null, null, null, null, null, "investigating", null, null));
        var page = service.listIssuesPage(null, null, null, null, null, 1, 1);
        assertEquals(2, page.getTotal());
        assertEquals(1, page.getRecords().size());
        assertEquals(1, page.getPage());
        assertEquals(1, page.getSize());
        assertTrue(page.getRecords().stream().anyMatch(item -> item.id().equals(first.id())
                || item.id().equals(second.id())));
        service.deleteIssue(first.id());
        service.deleteIssue(second.id());
    }
}
