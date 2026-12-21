package com.personalworkbench.service;

import com.personalworkbench.dto.req.AiIssueRecordRequest;
import com.personalworkbench.dto.req.AiIssueUpdateRequest;
import com.personalworkbench.dto.req.AiTokenCreateRequest;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class IssueAiServiceTest {
    private static final Path DATABASE = temporaryDatabase();

    @Autowired
    private IssueAiService issueAiService;

    @Autowired
    private ApiTokenService apiTokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-ai-test-", ".db");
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
    void should_record_issue_idempotently_and_append_timeline() {
        var req = new AiIssueRecordRequest("idem-001", "AI 幂等问题", null, "billing", "prod",
                "超时", null, null, null, null, "继续看日志", "investigating", null, null, "首次记录");
        var first = issueAiService.recordIssue(req);
        assertTrue(first.created());
        assertEquals(1, first.issue().issue().occurrenceCount());
        var second = issueAiService.recordIssue(req);
        assertFalse(second.created());
        assertEquals(first.issue().issue().id(), second.issue().issue().id());
        assertEquals(first.issue().timeline().size(), second.issue().timeline().size());
    }

    @Test
    void should_record_occurrence_without_overwriting_history() {
        var created = issueAiService.recordIssue(new AiIssueRecordRequest("idem-002", "再次发生样本", null,
                "core", "qa", "错误码 500", null, "查日志", null, null, null, "investigating", null, null, null));
        var updated = issueAiService.updateIssue(created.issue().issue().id(),
                new AiIssueUpdateRequest(null, null, null, null, null, null, "追加步骤", null, null,
                        null, null, null, null, "补充说明", true));
        assertEquals(2, updated.issue().occurrenceCount());
        assertTrue(updated.issue().steps().contains("追加步骤"));
        assertTrue(updated.timeline().stream().anyMatch(e -> "occurrence".equals(e.kind())));
    }

    @Test
    void should_hash_ai_token_and_revoke() {
        var created = apiTokenService.create(new AiTokenCreateRequest("测试助手", null));
        assertTrue(created.token().startsWith("wb_"));
        assertTrue(apiTokenService.authenticate(created.token()).isPresent());
        apiTokenService.revoke(created.id());
        assertTrue(apiTokenService.authenticate(created.token()).isEmpty());
        Integer rows = jdbc.queryForObject("SELECT COUNT(1) FROM ai_api_token WHERE token_hash IS NOT NULL",
                Integer.class);
        assertTrue(rows != null && rows >= 1);
    }
}