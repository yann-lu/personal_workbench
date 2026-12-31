package com.personalworkbench.mapper;

import com.personalworkbench.common.PageResult;
import com.personalworkbench.dto.req.IssueRecordRequest;
import com.personalworkbench.dto.req.ResourceLinkRequest;
import com.personalworkbench.dto.resp.IssueRecordResponse;
import com.personalworkbench.dto.resp.RequirementResponse;
import com.personalworkbench.dto.resp.ResourceLinkResponse;
import com.personalworkbench.dto.resp.SearchHitResponse;
import com.personalworkbench.service.RequirementTemplateSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * @author luyan
 * @classname WorkbenchExtensionMapper
 * @description 新增三表及云端搜索的 SQLite 数据访问
 * @since 2026-12-20
 */
@Repository
@RequiredArgsConstructor
public class WorkbenchExtensionMapper {
    private static final int SEARCH_LIMIT = 30;
    private final JdbcTemplate jdbc;

    private static final String REQUIREMENT_SELECT = """
            SELECT r.task_id, t.project_id, p.name AS project_name, t.title, r.next_step, r.external_url,
              r.local_ref, fv_stat.value_option_ids AS status_option_ids, r.updated_at
            FROM requirement r
            JOIN task t ON t.id = r.task_id AND t.deleted = 0
            JOIN project p ON p.id = t.project_id AND p.deleted = 0
            LEFT JOIN field f_stat ON f_stat.project_id = t.project_id AND f_stat.is_builtin = 1
              AND f_stat.name = 'status'
            LEFT JOIN task_field_value fv_stat ON fv_stat.task_id = t.id AND fv_stat.field_id = f_stat.id
            """;

    private static final RowMapper<RequirementResponse> REQUIREMENT_ROW = (rs, rowNum) ->
            new RequirementResponse(rs.getLong("task_id"), rs.getLong("project_id"), rs.getString("project_name"),
                    rs.getString("title"), rs.getString("next_step"), rs.getString("external_url"),
                    rs.getString("local_ref"), rs.getString("status_option_ids"), null,
                    date(rs.getString("updated_at")));

    private static final RowMapper<IssueRecordResponse> ISSUE_ROW = (rs, rowNum) ->
            new IssueRecordResponse(rs.getLong("id"), rs.getString("title"), date(rs.getString("occurred_at")),
                    rs.getString("system_name"), rs.getString("environment"), rs.getString("symptom"),
                    rs.getString("impact"), rs.getString("steps"), rs.getString("root_cause"),
                    rs.getString("resolution"), rs.getString("review_action"), rs.getString("status"),
                    nullableLong(rs.getLong("task_id"), rs.wasNull()),
                    nullableLong(rs.getLong("project_id"), rs.wasNull()), rs.getString("local_ref"),
                    rs.getInt("occurrence_count"), date(rs.getString("last_seen_at")),
                    date(rs.getString("created_at")), date(rs.getString("updated_at")));

    private static final RowMapper<ResourceLinkResponse> RESOURCE_ROW = (rs, rowNum) ->
            new ResourceLinkResponse(rs.getLong("id"), rs.getString("name"), rs.getString("url"),
                    rs.getString("description"), rs.getString("category"), rs.getString("tags"),
                    nullableLong(rs.getLong("project_id"), rs.wasNull()),
                    date(rs.getString("created_at")), date(rs.getString("updated_at")));

    private static LocalDateTime date(String raw) {
        return raw == null ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
    }

    private static Long nullableLong(long value, boolean wasNull) {
        return wasNull ? null : value;
    }

    public boolean taskExists(Long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM task WHERE id = ? AND deleted = 0", Integer.class, id) > 0;
    }

    public boolean projectExists(Long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM project WHERE id = ? AND deleted = 0", Integer.class, id) > 0;
    }

    public String projectName(Long id) {
        List<String> rows = jdbc.query("SELECT name FROM project WHERE id = ? AND deleted = 0",
                (rs, rowNum) -> rs.getString("name"), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void touchTaskUpdated(Long taskId, String now) {
        jdbc.update("UPDATE task SET updated_at = ? WHERE id = ?", now.replace('T', ' ').substring(0, 19), taskId);
    }

    public void insertRequirement(Long taskId, String nextStep, String externalUrl, String ref, String now) {
        String norm = RequirementTemplateSupport.normalizeExternalUrl(externalUrl);
        jdbc.update("INSERT INTO requirement (task_id, next_step, external_url, external_url_norm, local_ref,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                taskId, nextStep, externalUrl, norm, ref, now, now);
    }

    public List<RequirementResponse> listRequirements() {
        return jdbc.query(REQUIREMENT_SELECT + " ORDER BY r.updated_at DESC LIMIT 100", REQUIREMENT_ROW);
    }

    public PageResult<RequirementResponse> listRequirementsPage(Long projectId, String query, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (projectId != null) {
            where.append(" AND t.project_id = ?");
            args.add(projectId);
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.toLowerCase()
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            where.append(" AND (LOWER(t.title) LIKE ? ESCAPE '!' OR LOWER(r.next_step) LIKE ? ESCAPE '!')");
            args.add(like);
            args.add(like);
        }
        String countSql = "SELECT COUNT(*) FROM requirement r JOIN task t ON t.id = r.task_id"
                + " AND t.deleted = 0 JOIN project p ON p.id = t.project_id AND p.deleted = 0" + where;
        Long total = jdbc.queryForObject(countSql, Long.class, args.toArray());
        int offset = (page - 1) * size;
        String sql = REQUIREMENT_SELECT + where + " ORDER BY r.updated_at DESC LIMIT ? OFFSET ?";
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(offset);
        List<RequirementResponse> records = jdbc.query(sql, REQUIREMENT_ROW, pageArgs.toArray());
        return new PageResult<>(records, total == null ? 0L : total, page, size);
    }

    public RequirementResponse getRequirement(Long taskId) {
        List<RequirementResponse> rows = jdbc.query(REQUIREMENT_SELECT + " WHERE r.task_id = ?",
                REQUIREMENT_ROW, taskId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void updateRequirement(Long taskId, String nextStep, String externalUrl, String ref, String now) {
        String norm = RequirementTemplateSupport.normalizeExternalUrl(externalUrl);
        jdbc.update("UPDATE requirement SET next_step = ?, external_url = ?, external_url_norm = ?, local_ref = ?,"
                        + " updated_at = ? WHERE task_id = ?", nextStep, externalUrl, norm, ref, now, taskId);
    }

    public Long findStatusFieldId(Long projectId) {
        List<Long> rows = jdbc.query(
                "SELECT id FROM field WHERE project_id = ? AND is_builtin = 1 AND name = 'status' LIMIT 1",
                (rs, rowNum) -> rs.getLong("id"), projectId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private record IssueFilter(String whereClause, List<Object> args) {}

    private IssueFilter buildIssueFilter(String systemName, String status, LocalDate from, LocalDate to,
                                         Long taskId) {
        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();
        if (systemName != null) {
            where.append(" AND i.system_name = ?");
            args.add(systemName);
        }
        if (status != null) {
            where.append(" AND i.status = ?");
            args.add(status);
        }
        if (from != null) {
            where.append(" AND i.occurred_at >= ?");
            args.add(from.toString());
        }
        if (to != null) {
            where.append(" AND i.occurred_at < ?");
            args.add(to.plusDays(1).toString());
        }
        if (taskId != null) {
            where.append(" AND i.task_id = ?");
            args.add(taskId);
        }
        return new IssueFilter(where.toString(), args);
    }

    public List<IssueRecordResponse> listIssues(String systemName, String status, LocalDate from, LocalDate to,
                                                Long taskId) {
        IssueFilter filter = buildIssueFilter(systemName, status, from, to, taskId);
        String sql = "SELECT i.*, t.project_id FROM issue_record i"
                + " LEFT JOIN task t ON t.id = i.task_id AND t.deleted = 0 WHERE i.deleted = 0"
                + filter.whereClause() + " ORDER BY i.updated_at DESC, i.id DESC LIMIT 200";
        return jdbc.query(sql, ISSUE_ROW, filter.args().toArray());
    }

    public long countIssues(String systemName, String status, LocalDate from, LocalDate to, Long taskId) {
        IssueFilter filter = buildIssueFilter(systemName, status, from, to, taskId);
        String sql = "SELECT COUNT(*) FROM issue_record i WHERE i.deleted = 0" + filter.whereClause();
        Long total = jdbc.queryForObject(sql, Long.class, filter.args().toArray());
        return total == null ? 0L : total;
    }

    public PageResult<IssueRecordResponse> listIssuesPage(String systemName, String status, LocalDate from,
                                                           LocalDate to, Long taskId, int page, int size) {
        IssueFilter filter = buildIssueFilter(systemName, status, from, to, taskId);
        long total = countIssues(systemName, status, from, to, taskId);
        int offset = (page - 1) * size;
        String sql = "SELECT i.*, t.project_id FROM issue_record i"
                + " LEFT JOIN task t ON t.id = i.task_id AND t.deleted = 0 WHERE i.deleted = 0"
                + filter.whereClause() + " ORDER BY i.updated_at DESC, i.id DESC LIMIT ? OFFSET ?";
        List<Object> args = new ArrayList<>(filter.args());
        args.add(size);
        args.add(offset);
        List<IssueRecordResponse> records = jdbc.query(sql, ISSUE_ROW, args.toArray());
        return new PageResult<>(records, total, page, size);
    }

    public IssueRecordResponse getIssue(Long id) {
        List<IssueRecordResponse> rows = jdbc.query("SELECT i.*, t.project_id FROM issue_record i"
                + " LEFT JOIN task t ON t.id = i.task_id AND t.deleted = 0 WHERE i.id = ? AND i.deleted = 0",
                ISSUE_ROW, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Long insertIssue(IssueRecordRequest request, String title, String systemName, String environment,
                            String status, String ref, String now) {
        String seenAt = request.occurredAt() != null ? request.occurredAt().toString() : now;
        jdbc.update("INSERT INTO issue_record (title, occurred_at, system_name, environment, symptom, impact,"
                        + " steps, root_cause, resolution, review_action, status, task_id, local_ref,"
                        + " occurrence_count, last_seen_at, created_at, updated_at) VALUES"
                        + " (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)",
                title, request.occurredAt(), systemName, environment, request.symptom(), request.impact(),
                request.steps(), request.rootCause(), request.resolution(), request.reviewAction(), status,
                request.taskId(), ref, seenAt, now, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public void updateIssue(Long id, IssueRecordRequest request, String title, String systemName,
                            String environment, String status, String ref, String now) {
        jdbc.update("UPDATE issue_record SET title = ?, occurred_at = ?, system_name = ?, environment = ?,"
                        + " symptom = ?, impact = ?, steps = ?, root_cause = ?, resolution = ?, review_action = ?,"
                        + " status = ?, task_id = ?, local_ref = ?, updated_at = ? WHERE id = ?",
                title, request.occurredAt(), systemName, environment, request.symptom(), request.impact(),
                request.steps(), request.rootCause(), request.resolution(), request.reviewAction(), status,
                request.taskId(), ref, now, id);
    }

    public void deleteIssue(Long id, String now) {
        jdbc.update("UPDATE issue_record SET deleted = 1, updated_at = ? WHERE id = ?", now, id);
    }

    public List<ResourceLinkResponse> listResources() {
        return jdbc.query("SELECT id, name, url, description, category, tags, project_id, created_at, updated_at"
                + " FROM resource_link WHERE deleted = 0 ORDER BY updated_at DESC, id DESC LIMIT 200", RESOURCE_ROW);
    }

    public ResourceLinkResponse getResource(Long id) {
        List<ResourceLinkResponse> rows = jdbc.query("SELECT id, name, url, description, category, tags,"
                + " project_id, created_at, updated_at FROM resource_link WHERE id = ? AND deleted = 0",
                RESOURCE_ROW, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Long insertResource(ResourceLinkRequest request, String name, String url, String description,
                               String category, String tags, String now) {
        jdbc.update("INSERT INTO resource_link (name, url, description, category, tags, project_id,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                name, url, description, category, tags, request.projectId(), now, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public void updateResource(Long id, ResourceLinkRequest request, String name, String url,
                               String description, String category, String tags, String now) {
        jdbc.update("UPDATE resource_link SET name = ?, url = ?, description = ?, category = ?, tags = ?,"
                        + " project_id = ?, updated_at = ? WHERE id = ?",
                name, url, description, category, tags, request.projectId(), now, id);
    }

    public void deleteResource(Long id, String now) {
        jdbc.update("UPDATE resource_link SET deleted = 1, updated_at = ? WHERE id = ?", now, id);
    }

    public List<SearchHitResponse> search(String pattern) {
        List<SearchHitResponse> hits = new ArrayList<>();
        hits.addAll(jdbc.query("SELECT id, name, updated_at FROM project WHERE deleted = 0"
                        + " AND LOWER(name) LIKE ? ESCAPE '!' LIMIT ?", (rs, rowNum) ->
                        new SearchHitResponse("project", rs.getLong("id"), rs.getString("name"), "项目", "",
                                date(rs.getString("updated_at")), rs.getLong("id")), pattern, SEARCH_LIMIT));
        hits.addAll(jdbc.query("SELECT t.id, t.title, t.project_id, t.updated_at, p.name AS project_name"
                        + " FROM task t JOIN project p ON p.id = t.project_id WHERE t.deleted = 0 AND p.deleted = 0"
                        + " AND LOWER(t.title) LIKE ? ESCAPE '!' LIMIT ?", (rs, rowNum) ->
                        new SearchHitResponse("task", rs.getLong("id"), rs.getString("title"),
                                rs.getString("project_name"), "", date(rs.getString("updated_at")),
                                rs.getLong("project_id")), pattern, SEARCH_LIMIT));
        hits.addAll(jdbc.query("SELECT id, title, system_name, symptom, updated_at FROM issue_record"
                        + " WHERE deleted = 0 AND (LOWER(title) LIKE ? ESCAPE '!'"
                        + " OR LOWER(system_name) LIKE ? ESCAPE '!' OR LOWER(symptom) LIKE ? ESCAPE '!'"
                        + " OR LOWER(root_cause) LIKE ? ESCAPE '!' OR LOWER(review_action) LIKE ? ESCAPE '!') LIMIT ?",
                (rs, rowNum) -> new SearchHitResponse("issue", rs.getLong("id"), rs.getString("title"),
                        rs.getString("system_name"), excerpt(rs.getString("symptom")),
                        date(rs.getString("updated_at")), null), pattern, pattern, pattern, pattern, pattern,
                SEARCH_LIMIT));
        hits.addAll(jdbc.query("SELECT r.task_id, r.next_step, t.title, t.project_id, p.name AS project_name,"
                        + " r.updated_at FROM requirement r JOIN task t ON t.id = r.task_id AND t.deleted = 0"
                        + " JOIN project p ON p.id = t.project_id AND p.deleted = 0"
                        + " WHERE LOWER(t.title) LIKE ? ESCAPE '!' OR LOWER(r.next_step) LIKE ? ESCAPE '!' LIMIT ?",
                (rs, rowNum) -> new SearchHitResponse("requirement", rs.getLong("task_id"),
                        rs.getString("title"), rs.getString("project_name"),
                        excerpt(rs.getString("next_step")), date(rs.getString("updated_at")),
                        rs.getLong("project_id")), pattern, pattern, SEARCH_LIMIT));
        hits.addAll(jdbc.query("SELECT id, name, category, description, updated_at FROM resource_link"
                        + " WHERE deleted = 0 AND (LOWER(name) LIKE ? ESCAPE '!'"
                        + " OR LOWER(description) LIKE ? ESCAPE '!' OR LOWER(tags) LIKE ? ESCAPE '!') LIMIT ?",
                (rs, rowNum) -> new SearchHitResponse("resource", rs.getLong("id"), rs.getString("name"),
                        rs.getString("category"), excerpt(rs.getString("description")),
                        date(rs.getString("updated_at")), null), pattern, pattern, pattern, SEARCH_LIMIT));
        return hits;
    }

    private String excerpt(String value) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), 160));
    }
}
