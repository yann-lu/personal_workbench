package com.personalworkbench.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SQLite 存量库列迁移器（幂等）。
 *
 * <p>用途：schema.sql 中全部使用 CREATE TABLE IF NOT EXISTS，对已存在的旧表
 * 不会自动补新增列（如 task.repeat_rule、task.done_at）。本 Runner 在应用启动时
 * 检查相关表实际结构，缺列则执行 ALTER TABLE 补齐，保证存量数据库平滑升级。
 *
 * <p>幂等原理：每次启动先执行 {@code PRAGMA table_info(表名)} 读取现有列名集合，
 * 仅当目标列不存在时才执行 ALTER TABLE；重复启动不会重复加列
 * （SQLite 对重复 ADD COLUMN 会报错，故必须先判断）。
 *
 * <p>启动韧性：整体 try-catch，迁移失败仅记录 error 日志、不抛出异常阻断启动
 * ——表/列缺失问题会在后续功能实际访问数据库时暴露，避免一次迁移异常导致
 * 整个应用无法启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaMigrator implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public void run(String... args) {
        try {
            migrateStatusFieldRoles();
            addColumnIfMissing("task", "repeat_rule", "`repeat_rule` VARCHAR(32)");
            addColumnIfMissing("task", "done_at", "`done_at` DATETIME");
            addColumnIfMissing("task", "parent_id", "`parent_id` BIGINT");
            addIndexIfMissing("task", "idx_task_parent",
                    "CREATE INDEX `idx_task_parent` ON `task` (`parent_id`)");
            migrateInboxTaskColumns();
            migrateIssueAiColumns();
            migrateRequirementAiColumns();
            ensureAiTables();
            ensureV2Tables();
            ensureLearningPlanTables();
        } catch (Exception e) {
            log.error("SchemaMigrator 执行失败，跳过列迁移（不阻断启动）", e);
        }
    }

    /**
     * 独立任务复用原有收件箱表：旧记录保持 scheduled_date / completed_at 为空，
     * 仍按原语义作为未整理捕获物展示；新记录可安排日期、分类并独立完成。
     */
    private void migrateInboxTaskColumns() {
        addColumnIfMissing("inbox_task", "scheduled_date", "`scheduled_date` VARCHAR(10)");
        addColumnIfMissing("inbox_task", "category", "`category` VARCHAR(16)");
        addColumnIfMissing("inbox_task", "completed_at", "`completed_at` DATETIME");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS `idx_inbox_task_schedule`"
                + " ON `inbox_task` (`deleted`, `done`, `scheduled_date`, `completed_at`)");
    }

    /**
     * 存量数据迁移：给内置 status 字段选项补 role 标记（o1=todo、o3=done）。
     * 已存在任何 role 标记的字段跳过，整体幂等；单个字段解析失败只记日志不阻断。
     */
    private void migrateStatusFieldRoles() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, options_json FROM field WHERE is_builtin = 1 AND name = 'status'");
        for (Map<String, Object> row : rows) {
            Object rawJson = row.get("options_json");
            if (rawJson == null || rawJson.toString().isBlank()) {
                continue;
            }
            try {
                ArrayNode options = (ArrayNode) objectMapper.readTree(rawJson.toString());
                boolean changed = false;
                for (var optionNode : options) {
                    ObjectNode option = (ObjectNode) optionNode;
                    String id = option.path("id").asText("");
                    if (option.hasNonNull("role")) {
                        continue;
                    }
                    if ("o1".equals(id)) {
                        option.put("role", "todo");
                        changed = true;
                    } else if ("o3".equals(id)) {
                        option.put("role", "done");
                        changed = true;
                    }
                }
                if (changed) {
                    jdbcTemplate.update("UPDATE field SET options_json = ? WHERE id = ?",
                            objectMapper.writeValueAsString(options), row.get("id"));
                    log.info("已为 status 字段 {} 补 role 标记（存量数据自动升级）", row.get("id"));
                }
            } catch (Exception ex) {
                log.warn("status 字段 {} 的 role 迁移失败，已跳过", row.get("id"), ex);
            }
        }
    }

    /**
     * 若表缺少指定列则补齐（ALTER TABLE ... ADD COLUMN，幂等）。
     *
     * @param table     表名
     * @param column    列名
     * @param columnDdl 列定义（含列名），如 {@code `repeat_rule` VARCHAR(32)}
     */
    private void addColumnIfMissing(String table, String column, String columnDdl) {
        Set<String> columns = new HashSet<>(jdbcTemplate.query(
                "PRAGMA table_info(`" + table + "`)",
                (rs, rowNum) -> rs.getString("name")));
        if (columns.contains(column)) {
            log.debug("{}.{} 列已存在，跳过迁移", table, column);
            return;
        }
        jdbcTemplate.execute("ALTER TABLE `" + table + "` ADD COLUMN " + columnDdl);
        log.info("已为 {} 表补列：{}（存量库自动升级）", table, columnDdl);
    }

    /**
     * 若表缺少指定索引则创建（幂等）。
     *
     * <p>用于依赖迁移列的索引：schema.sql 在列迁移之前执行，直接 CREATE INDEX
     * 会因存量库缺列而失败，故改在迁移器补列之后创建。
     *
     * @param table    索引所属表名
     * @param index    索引名
     * @param createDdl 创建索引完整 DDL
     */
    private void migrateIssueAiColumns() {
        addColumnIfMissing("issue_record", "idempotency_key", "`idempotency_key` VARCHAR(64)");
        addColumnIfMissing("issue_record", "occurrence_count",
                "`occurrence_count` INT NOT NULL DEFAULT 1");
        addColumnIfMissing("issue_record", "last_seen_at", "`last_seen_at` DATETIME");
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS `uq_issue_idempotency_key` ON `issue_record`"
                        + " (`idempotency_key`) WHERE `idempotency_key` IS NOT NULL");
    }

    private void migrateRequirementAiColumns() {
        addColumnIfMissing("requirement", "external_url_norm", "`external_url_norm` VARCHAR(512)");
        addColumnIfMissing("requirement", "idempotency_key", "`idempotency_key` VARCHAR(64)");
        addColumnIfMissing("requirement", "content_fingerprint", "`content_fingerprint` VARCHAR(64)");
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS `uq_requirement_idempotency_key` ON `requirement`"
                        + " (`idempotency_key`) WHERE `idempotency_key` IS NOT NULL");
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS `uq_requirement_external_url_norm` ON `requirement`"
                        + " (`external_url_norm`) WHERE `external_url_norm` IS NOT NULL");
        addColumnIfMissing("ai_api_token", "scopes", "`scopes` VARCHAR(128)");
    }

    private void ensureAiTables() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `ai_api_token` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `name` VARCHAR(64) NOT NULL,
                  `token_prefix` VARCHAR(16) NOT NULL,
                  `token_hash` VARCHAR(128) NOT NULL,
                  `scopes` VARCHAR(128),
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `revoked_at` DATETIME,
                  `last_used_at` DATETIME
                )""");
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS `uq_ai_api_token_hash` ON `ai_api_token` (`token_hash`)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `issue_timeline` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `issue_id` INTEGER NOT NULL,
                  `kind` VARCHAR(32) NOT NULL,
                  `content` TEXT NOT NULL,
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                )""");
        jdbcTemplate.execute(
                "CREATE INDEX IF NOT EXISTS `idx_issue_timeline_issue`"
                        + " ON `issue_timeline` (`issue_id`, `created_at`)");
    }

    /** V2 增量表幂等补建；不修改旧表结构，存量数据库可原地升级。 */
    private void ensureV2Tables() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `learning_track` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `name` VARCHAR(128) NOT NULL,
                  `summary` VARCHAR(512),
                  `task_id` INTEGER NOT NULL,
                  `local_ref` VARCHAR(64),
                  `next_step` VARCHAR(512),
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `deleted` TINYINT NOT NULL DEFAULT 0
                )""");
        jdbcTemplate.execute(
                "CREATE INDEX IF NOT EXISTS `idx_learning_track_task` ON `learning_track` (`task_id`)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `tracebot_config` (
                  `id` INTEGER PRIMARY KEY,
                  `entry_url` VARCHAR(512),
                  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                )""");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `issue_tracebot_record` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `issue_id` INTEGER NOT NULL,
                  `idempotency_key` VARCHAR(64) NOT NULL,
                  `summary` TEXT NOT NULL,
                  `conclusion` TEXT NOT NULL,
                  `session_ref` VARCHAR(512),
                  `status_before` VARCHAR(16),
                  `status_after` VARCHAR(16),
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                )""");
        jdbcTemplate.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS `uq_issue_tracebot_key`"
                        + " ON `issue_tracebot_record` (`idempotency_key`)");
        jdbcTemplate.execute(
                "CREATE INDEX IF NOT EXISTS `idx_issue_tracebot_issue`"
                        + " ON `issue_tracebot_record` (`issue_id`, `created_at`)");
    }

    /** 一句话学习计划与步骤：独立于旧 learning_track，保留旧进度数据。 */
    private void ensureLearningPlanTables() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `learning_plan` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `title` VARCHAR(120) NOT NULL,
                  `goal` TEXT NOT NULL,
                  `summary` VARCHAR(500),
                  `base` VARCHAR(300),
                  `daily_minutes` INTEGER,
                  `model` VARCHAR(128),
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `deleted` TINYINT NOT NULL DEFAULT 0
                )""");
        jdbcTemplate.execute(
                "CREATE INDEX IF NOT EXISTS `idx_learning_plan_updated`"
                        + " ON `learning_plan` (`deleted`, `updated_at`)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS `learning_plan_step` (
                  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
                  `plan_id` INTEGER NOT NULL,
                  `sort_order` INTEGER NOT NULL,
                  `title` VARCHAR(120) NOT NULL,
                  `action` TEXT NOT NULL,
                  `acceptance` TEXT NOT NULL,
                  `completed_at` DATETIME,
                  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                )""");
        jdbcTemplate.execute(
                "CREATE INDEX IF NOT EXISTS `idx_learning_plan_step_plan`"
                        + " ON `learning_plan_step` (`plan_id`, `sort_order`)");
    }

    private void addIndexIfMissing(String table, String index, String createDdl) {
        Set<String> indexes = new HashSet<>(jdbcTemplate.query(
                "PRAGMA index_list(`" + table + "`)",
                (rs, rowNum) -> rs.getString("name")));
        if (indexes.contains(index)) {
            log.debug("{}.{} 索引已存在，跳过迁移", table, index);
            return;
        }
        jdbcTemplate.execute(createDdl);
        log.info("已为 {} 表补建索引：{}（存量库自动升级）", table, index);
    }
}
