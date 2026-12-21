package com.personalworkbench.mapper;

import com.personalworkbench.dto.req.AiIssueRecordRequest;
import com.personalworkbench.dto.resp.IssueTimelineEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class IssueAiMapper {
    private final JdbcTemplate jdbc;

    private static LocalDateTime date(String raw) {
        return raw == null ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
    }

    private static final RowMapper<IssueTimelineEntry> TIMELINE_ROW = (rs, rowNum) ->
            new IssueTimelineEntry(rs.getLong("id"), rs.getString("kind"), rs.getString("content"),
                    date(rs.getString("created_at")));

    public Long findIssueIdByIdempotencyKey(String key) {
        List<Long> ids = jdbc.query(
                "SELECT id FROM issue_record WHERE deleted = 0 AND idempotency_key = ? LIMIT 1",
                (rs, rowNum) -> rs.getLong("id"), key);
        return ids.isEmpty() ? null : ids.get(0);
    }

    public Long insertIssue(AiIssueRecordRequest request, String title, String systemName, String environment,
                            String status, String ref, String now, String seenAt) {
        jdbc.update("""
                INSERT INTO issue_record (title, occurred_at, system_name, environment, symptom, impact,
                  steps, root_cause, resolution, review_action, status, task_id, local_ref, idempotency_key,
                  occurrence_count, last_seen_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)""",
                title, request.occurredAt(), systemName, environment, request.symptom(), request.impact(),
                request.steps(), request.rootCause(), request.resolution(), request.reviewAction(), status,
                request.taskId(), ref, request.idempotencyKey(), seenAt, now, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public void appendTimeline(Long issueId, String kind, String content, String now) {
        jdbc.update("INSERT INTO issue_timeline (issue_id, kind, content, created_at) VALUES (?, ?, ?, ?)",
                issueId, kind, content, now);
    }

    public List<IssueTimelineEntry> listTimeline(Long issueId) {
        return jdbc.query("SELECT id, kind, content, created_at FROM issue_timeline WHERE issue_id = ?"
                        + " ORDER BY created_at ASC, id ASC",
                TIMELINE_ROW, issueId);
    }

    public void patchIssue(Long id, String title, LocalDateTime occurredAt, String systemName, String environment,
                           String symptom, String impact, String steps, String rootCause, String resolution,
                           String reviewAction, String status, Long taskId, String localRef, int occurrenceCount,
                           String lastSeenAt, String now) {
        jdbc.update("""
                UPDATE issue_record SET title = ?, occurred_at = ?, system_name = ?, environment = ?,
                  symptom = ?, impact = ?, steps = ?, root_cause = ?, resolution = ?, review_action = ?,
                  status = ?, task_id = ?, local_ref = ?, occurrence_count = ?, last_seen_at = ?,
                  updated_at = ? WHERE id = ?""",
                title, occurredAt, systemName, environment, symptom, impact, steps, rootCause, resolution,
                reviewAction, status, taskId, localRef, occurrenceCount, lastSeenAt, now, id);
    }

    public List<Long> searchIssueIds(String query, String systemName, String status, LocalDate from, LocalDate to,
                                     Long taskId, int limit) {
        StringBuilder sql = new StringBuilder("SELECT i.id FROM issue_record i WHERE i.deleted = 0");
        List<Object> args = new ArrayList<>();
        if (query != null) {
            String pattern = "%" + query.toLowerCase()
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            sql.append(" AND (LOWER(i.title) LIKE ? ESCAPE '!' OR LOWER(i.symptom) LIKE ? ESCAPE '!'"
                    + " OR LOWER(i.system_name) LIKE ? ESCAPE '!')");
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        if (systemName != null) {
            sql.append(" AND i.system_name = ?");
            args.add(systemName);
        }
        if (status != null) {
            sql.append(" AND i.status = ?");
            args.add(status);
        }
        if (from != null) {
            sql.append(" AND i.occurred_at >= ?");
            args.add(from.toString());
        }
        if (to != null) {
            sql.append(" AND i.occurred_at < ?");
            args.add(to.plusDays(1).toString());
        }
        if (taskId != null) {
            sql.append(" AND i.task_id = ?");
            args.add(taskId);
        }
        sql.append(" ORDER BY i.updated_at DESC, i.id DESC LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, rowNum) -> rs.getLong("id"), args.toArray());
    }
}