package com.personalworkbench.service;

import com.personalworkbench.dto.req.AiRequirementRecordRequest;
import com.personalworkbench.dto.req.AiRequirementUpdateRequest;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class RequirementAiServiceTest {
    private static final Path DATABASE = temporaryDatabase();

    @Autowired
    private RequirementAiService requirementAiService;

    @Autowired
    private ApiTokenService apiTokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-req-ai-test-", ".db");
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

  private long seedProject() {
    jdbc.update("INSERT INTO project (name) VALUES (?)", "AI需求项目");
    return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
  }

    @Test
    void should_record_requirement_idempotently_by_key_and_url() {
        long projectId = seedProject();
        var req = new AiRequirementRecordRequest("req-idem-1", "登录改版", "http://corp.example/require/1001",
                "背景", "目标", "验收", "下一步", "文档", projectId, null, null, null);
        var first = requirementAiService.recordRequirement(req);
        assertTrue(first.created());
        var second = requirementAiService.recordRequirement(req);
        assertFalse(second.created());
        assertEquals(first.requirement().taskId(), second.requirement().taskId());
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM requirement WHERE idempotency_key = ?", Integer.class, "req-idem-1");
        assertEquals(1, count);
    }

    @Test
    void should_conflict_when_same_key_different_title() {
        long projectId = seedProject();
        requirementAiService.recordRequirement(new AiRequirementRecordRequest("req-conflict", "标题A", null,
                null, null, null, null, null, projectId, null, null, null));
        assertThrows(Exception.class, () -> requirementAiService.recordRequirement(
                new AiRequirementRecordRequest("req-conflict", "标题B", null,
                        null, null, null, null, null, projectId, null, null, null)));
    }

    @Test
    void should_update_status_and_search() {
        long projectId = seedProject();
        var created = requirementAiService.recordRequirement(new AiRequirementRecordRequest("req-upd", "搜索样本",
                null, "背", "目", "验", "步", null, projectId, null, null, null));
        requirementAiService.updateRequirement(created.requirement().taskId(),
                new AiRequirementUpdateRequest(null, null, "新背景", null, null, "新下一步", null, null, null));
        var hits = requirementAiService.searchRequirements("搜索", projectId);
        assertTrue(hits.stream().anyMatch(h -> h.taskId().equals(created.requirement().taskId())));
        assertTrue(hits.get(0).background().contains("新背景"));
    }

    @Test
    void should_support_scoped_tokens() {
        var issuesOnly = apiTokenService.create(new AiTokenCreateRequest("仅问题", "issues"));
        assertTrue(issuesOnly.token().startsWith("wb_"));
        var reqOnly = apiTokenService.create(new AiTokenCreateRequest("仅需求", "requirements"));
        assertTrue(reqOnly.token().startsWith("wb_"));
        var legacy = apiTokenService.create(new AiTokenCreateRequest("旧令牌全量", null));
        assertTrue(apiTokenService.authenticate(legacy.token()).isPresent());
    }
}