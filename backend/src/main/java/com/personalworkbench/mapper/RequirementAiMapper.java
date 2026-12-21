package com.personalworkbench.mapper;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class RequirementAiMapper {
    private final JdbcTemplate jdbc;

    public record ExistingRequirement(Long taskId, String fingerprint) {}

    public ExistingRequirement findByIdempotencyKey(String key) {
        List<ExistingRequirement> rows = jdbc.query(
                "SELECT task_id, content_fingerprint FROM requirement WHERE idempotency_key = ? LIMIT 1",
                (rs, rowNum) -> new ExistingRequirement(rs.getLong("task_id"), rs.getString("content_fingerprint")),
                key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public ExistingRequirement findByExternalUrlNorm(String norm) {
        List<ExistingRequirement> rows = jdbc.query(
                "SELECT task_id, content_fingerprint FROM requirement WHERE external_url_norm = ? LIMIT 1",
                (rs, rowNum) -> new ExistingRequirement(rs.getLong("task_id"), rs.getString("content_fingerprint")),
                norm);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void insertRequirementMeta(Long taskId, String nextStep, String externalUrl, String externalUrlNorm,
            String ref, String idempotencyKey, String fingerprint, String now) {
        jdbc.update("INSERT INTO requirement (task_id, next_step, external_url, external_url_norm, local_ref,"
                        + " idempotency_key, content_fingerprint, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                taskId, nextStep, externalUrl, externalUrlNorm, ref, idempotencyKey, fingerprint, now, now);
    }

    public void updateRequirementMeta(Long taskId, String nextStep, String externalUrl, String externalUrlNorm,
            String ref, String fingerprint, String now) {
        jdbc.update("UPDATE requirement SET next_step = ?, external_url = ?, external_url_norm = ?, local_ref = ?,"
                        + " content_fingerprint = ?, updated_at = ? WHERE task_id = ?",
                nextStep, externalUrl, externalUrlNorm, ref, fingerprint, now, taskId);
    }

    public List<Long> searchTaskIds(String query, Long projectId, int limit) {
        String like = query == null ? null : "%" + query.toLowerCase()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        StringBuilder sql = new StringBuilder(
                "SELECT r.task_id FROM requirement r JOIN task t ON t.id = r.task_id"
                        + " WHERE t.deleted = 0");
        List<Object> args = new java.util.ArrayList<>();
        if (projectId != null) {
            sql.append(" AND t.project_id = ?");
            args.add(projectId);
        }
        if (like != null) {
            sql.append(" AND (LOWER(t.title) LIKE ? ESCAPE '!'"
                    + " OR LOWER(r.next_step) LIKE ? ESCAPE '!'"
                    + " OR LOWER(r.external_url) LIKE ? ESCAPE '!')");
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY r.updated_at DESC LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, rowNum) -> rs.getLong("task_id"), args.toArray());
    }

    public List<RequirementLinkSummaryRow> listIssuesForTask(Long taskId) {
        return jdbc.query(
                "SELECT id, title, status FROM issue_record WHERE deleted = 0 AND task_id = ? ORDER BY updated_at DESC",
                (rs, rowNum) -> new RequirementLinkSummaryRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("status")),
                taskId);
    }

    public List<RequirementLinkSummaryRow> listChildTasks(Long parentId) {
        return jdbc.query(
                "SELECT id, title FROM task WHERE deleted = 0 AND parent_id = ? ORDER BY sort, id",
                (rs, rowNum) -> new RequirementLinkSummaryRow(rs.getLong("id"), rs.getString("title"), null),
                parentId);
    }

    public String statusOptionId(Long taskId) {
        List<String> rows = jdbc.query("""
                SELECT fv.value_option_ids FROM task_field_value fv
                JOIN field f ON f.id = fv.field_id AND f.is_builtin = 1 AND f.name = 'status'
                JOIN task t ON t.id = fv.task_id AND t.project_id = f.project_id
                WHERE fv.task_id = ? LIMIT 1
                """, (rs, rowNum) -> rs.getString("value_option_ids"), taskId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> listActiveProjects() {
        return jdbc.queryForList("SELECT id, name FROM project WHERE deleted = 0 ORDER BY id");
    }

    public record RequirementLinkSummaryRow(Long id, String title, String context) {}
}