package com.personalworkbench.mapper;

import com.personalworkbench.dto.resp.V2Responses;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * V2 学习关联、TraceBot 配置与人工回填记录的 SQLite 访问。
 *
 * @author luyan
 */
@Repository
@RequiredArgsConstructor
public class V2Mapper {
    private final JdbcTemplate jdbc;

    private static LocalDateTime date(String raw) {
        return raw == null ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
    }

    private static final RowMapper<V2Responses.TraceBotRecordResponse> RECORD_ROW = (rs, rowNum) ->
            new V2Responses.TraceBotRecordResponse(rs.getLong("id"), rs.getLong("issue_id"),
                    rs.getString("idempotency_key"), rs.getString("summary"), rs.getString("conclusion"),
                    rs.getString("session_ref"), rs.getString("status_before"), rs.getString("status_after"),
                    date(rs.getString("created_at")));

    public record TaskInfo(Long taskId, Long projectId, String projectName, String title, boolean done) {
    }

    public record TrackRow(Long id, String name, String summary, Long taskId, String localRef, String nextStep,
                           LocalDateTime updatedAt) {
    }

    public record StepRow(Long id, String title, boolean done) {
    }

    public String findTraceBotEntryUrl() {
        List<String> rows = jdbc.query("SELECT entry_url FROM tracebot_config WHERE id = 1",
                (rs, rowNum) -> rs.getString("entry_url"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public LocalDateTime findTraceBotUpdatedAt() {
        List<String> rows = jdbc.query("SELECT updated_at FROM tracebot_config WHERE id = 1",
                (rs, rowNum) -> rs.getString("updated_at"));
        return rows.isEmpty() ? null : date(rows.get(0));
    }

    public void saveTraceBotEntryUrl(String entryUrl, String now) {
        jdbc.update("INSERT INTO tracebot_config (id, entry_url, updated_at) VALUES (1, ?, ?)"
                + " ON CONFLICT(id) DO UPDATE SET entry_url = excluded.entry_url, updated_at = excluded.updated_at",
                entryUrl, now);
    }

    public V2Responses.TraceBotRecordResponse findTraceRecordByKey(String key) {
        List<V2Responses.TraceBotRecordResponse> rows = jdbc.query(
                "SELECT * FROM issue_tracebot_record WHERE idempotency_key = ?", RECORD_ROW, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public int insertTraceRecordIfAbsent(Long issueId, String key, String summary, String conclusion,
                                         String sessionRef, String statusBefore, String statusAfter, String now) {
        return jdbc.update("INSERT OR IGNORE INTO issue_tracebot_record"
                        + " (issue_id, idempotency_key, summary, conclusion, session_ref, status_before,"
                        + " status_after, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                issueId, key, summary, conclusion, sessionRef, statusBefore, statusAfter, now);
    }

    public List<V2Responses.TraceBotRecordResponse> listTraceRecords(Long issueId) {
        return jdbc.query("SELECT * FROM issue_tracebot_record WHERE issue_id = ?"
                + " ORDER BY created_at DESC, id DESC LIMIT 20", RECORD_ROW, issueId);
    }

    public TaskInfo findTaskInfo(Long taskId) {
        List<TaskInfo> rows = jdbc.query("SELECT t.id, t.project_id, p.name AS project_name, t.title, t.done_at"
                        + " FROM task t JOIN project p ON p.id = t.project_id AND p.deleted = 0"
                        + " WHERE t.id = ? AND t.deleted = 0",
                (rs, rowNum) -> new TaskInfo(rs.getLong("id"), rs.getLong("project_id"),
                        rs.getString("project_name"), rs.getString("title"),
                        rs.getString("done_at") != null), taskId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<StepRow> listChildSteps(Long taskId) {
        return jdbc.query("SELECT id, title, done_at FROM task WHERE parent_id = ? AND deleted = 0"
                        + " ORDER BY sort ASC, id ASC",
                (rs, rowNum) -> new StepRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("done_at") != null), taskId);
    }

    private static final RowMapper<TrackRow> TRACK_ROW = (rs, rowNum) ->
            new TrackRow(rs.getLong("id"), rs.getString("name"), rs.getString("summary"),
                    rs.getLong("task_id"), rs.getString("local_ref"), rs.getString("next_step"),
                    date(rs.getString("updated_at")));

    public List<TrackRow> listLearningTracks() {
        return jdbc.query("SELECT l.* FROM learning_track l JOIN task t ON t.id = l.task_id AND t.deleted = 0"
                + " JOIN project p ON p.id = t.project_id AND p.deleted = 0"
                + " WHERE l.deleted = 0 ORDER BY l.updated_at DESC, l.id DESC", TRACK_ROW);
    }

    public TrackRow getLearningTrack(Long id) {
        List<TrackRow> rows = jdbc.query("SELECT l.* FROM learning_track l"
                + " JOIN task t ON t.id = l.task_id AND t.deleted = 0"
                + " JOIN project p ON p.id = t.project_id AND p.deleted = 0"
                + " WHERE l.id = ? AND l.deleted = 0", TRACK_ROW, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Long insertLearningTrack(String name, String summary, Long taskId, String localRef, String nextStep,
                                    String now) {
        jdbc.update("INSERT INTO learning_track (name, summary, task_id, local_ref, next_step, created_at,"
                        + " updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                name, summary, taskId, localRef, nextStep, now, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public void updateLearningTrack(Long id, String name, String summary, Long taskId, String localRef,
                                    String nextStep, String now) {
        jdbc.update("UPDATE learning_track SET name = ?, summary = ?, task_id = ?, local_ref = ?, next_step = ?,"
                        + " updated_at = ? WHERE id = ? AND deleted = 0",
                name, summary, taskId, localRef, nextStep, now, id);
    }

    public void deleteLearningTrack(Long id, String now) {
        jdbc.update("UPDATE learning_track SET deleted = 1, updated_at = ? WHERE id = ?", now, id);
    }
}
