package com.personalworkbench.config;

import com.personalworkbench.dto.req.AiTokenCreateRequest;
import com.personalworkbench.service.ApiTokenService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiTokenScopeIntegrationTest {
    private static final Path DATABASE = temporaryDatabase();

    @LocalServerPort
    private int port;

    @Autowired
    private ApiTokenService apiTokenService;

    private final HttpClient http = HttpClient.newHttpClient();

    private static Path temporaryDatabase() {
        try {
            return Files.createTempFile("workbench-scope-test-", ".db");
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

    @BeforeEach
    void ensureAdmin() {
        // DataInitializer runs on empty DB
    }

    @Test
    void should_allow_legacy_token_without_scopes_for_issues_and_requirements() throws Exception {
        String token = apiTokenService.create(new AiTokenCreateRequest("legacy", null)).token();
        assertEquals(200, get("/api/ai/issues/search?q=x", token).statusCode());
        assertEquals(200, get("/api/ai/requirements/search", token).statusCode());
        assertEquals(200, get("/api/ai/projects", token).statusCode());
    }

    @Test
    void should_deny_requirements_when_token_is_issues_only() throws Exception {
        String issues = apiTokenService.create(new AiTokenCreateRequest("issues-only", "issues")).token();
        String requirements = apiTokenService.create(new AiTokenCreateRequest("req-only", "requirements")).token();
        assertEquals(200, get("/api/ai/issues/search?q=x", issues).statusCode());
        assertEquals(401, get("/api/ai/requirements/search", issues).statusCode());
        assertEquals(401, get("/api/ai/projects", issues).statusCode());
        assertEquals(401, get("/api/ai/issues/search?q=x", requirements).statusCode());
        assertEquals(200, get("/api/ai/requirements/search", requirements).statusCode());
        assertEquals(200, get("/api/ai/projects", requirements).statusCode());
    }

    @Test
    void should_reject_revoked_token() throws Exception {
        var created = apiTokenService.create(new AiTokenCreateRequest("revoke-me", "issues,requirements"));
        apiTokenService.revoke(created.id());
        assertEquals(401, get("/api/ai/issues/search?q=x", created.token()).statusCode());
    }

    private HttpResponse<String> get(String path, String bearer) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", "Bearer " + bearer)
                .header("Accept", "application/json")
                .GET()
                .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }
}