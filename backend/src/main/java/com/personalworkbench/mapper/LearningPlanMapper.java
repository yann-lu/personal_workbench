package com.personalworkbench.mapper;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 学习计划与步骤的 SQLite 访问。
 *
 * @author luyan
 */
@Repository
@RequiredArgsConstructor
public class LearningPlanMapper {
    private static LocalDateTime date(String raw) {
        return raw == null || raw.isBlank() ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
    }

    private final JdbcTemplate jdbc;

    public List<LearningPlanRow> listPlans() {
        return jdbc.query("SELECT id, title, goal, summary, base, daily_minutes, model, created_at, updated_at"
                        + " FROM learning_plan WHERE deleted = 0 ORDER BY updated_at DESC, id DESC",
                (rs, rowNum) -> new LearningPlanRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("goal"), rs.getString("summary"), rs.getString("base"),
                        (Integer) rs.getObject("daily_minutes"), rs.getString("model"),
                        date(rs.getString("created_at")), date(rs.getString("updated_at"))));
    }

    public LearningPlanRow getPlan(Long id) {
        List<LearningPlanRow> rows = jdbc.query(
                "SELECT id, title, goal, summary, base, daily_minutes, model, created_at, updated_at"
                        + " FROM learning_plan WHERE id = ? AND deleted = 0",
                (rs, rowNum) -> new LearningPlanRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("goal"), rs.getString("summary"), rs.getString("base"),
                        (Integer) rs.getObject("daily_minutes"), rs.getString("model"),
                        date(rs.getString("created_at")), date(rs.getString("updated_at"))), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<LearningPlanStepRow> listSteps(Long planId) {
        return jdbc.query("SELECT id, plan_id, sort_order, title, action, acceptance, completed_at"
                        + " FROM learning_plan_step WHERE plan_id = ? ORDER BY sort_order ASC, id ASC",
                (rs, rowNum) -> new LearningPlanStepRow(rs.getLong("id"), rs.getLong("plan_id"),
                        rs.getInt("sort_order"), rs.getString("title"), rs.getString("action"),
                        rs.getString("acceptance"), date(rs.getString("completed_at"))), planId);
    }

    public LearningPlanStepRow getStep(Long planId, Long stepId) {
        List<LearningPlanStepRow> rows = jdbc.query(
                "SELECT id, plan_id, sort_order, title, action, acceptance, completed_at"
                        + " FROM learning_plan_step WHERE id = ? AND plan_id = ?",
                (rs, rowNum) -> new LearningPlanStepRow(rs.getLong("id"), rs.getLong("plan_id"),
                        rs.getInt("sort_order"), rs.getString("title"), rs.getString("action"),
                        rs.getString("acceptance"), date(rs.getString("completed_at"))), stepId, planId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Long insertPlan(String title, String goal, String summary, String base, Integer dailyMinutes,
                           String model, String now) {
        jdbc.update("INSERT INTO learning_plan"
                        + " (title, goal, summary, base, daily_minutes, model, created_at, updated_at, deleted)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)",
                title, goal, summary, base, dailyMinutes, model, now, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public void insertStep(Long planId, int sortOrder, String title, String action, String acceptance,
                           String now) {
        jdbc.update("INSERT INTO learning_plan_step"
                        + " (plan_id, sort_order, title, action, acceptance, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                planId, sortOrder, title, action, acceptance, now, now);
    }

    public void completeStep(Long stepId, String now) {
        jdbc.update("UPDATE learning_plan_step SET completed_at = COALESCE(completed_at, ?), updated_at = ?"
                + " WHERE id = ?", now, now, stepId);
    }

    public void reopenStep(Long stepId, String now) {
        jdbc.update("UPDATE learning_plan_step SET completed_at = NULL, updated_at = ? WHERE id = ?",
                now, stepId);
    }

    public void touchPlan(Long planId, String now) {
        jdbc.update("UPDATE learning_plan SET updated_at = ? WHERE id = ? AND deleted = 0", now, planId);
    }

    public void deletePlan(Long planId, String now) {
        jdbc.update("UPDATE learning_plan SET deleted = 1, updated_at = ? WHERE id = ? AND deleted = 0",
                now, planId);
    }
}
