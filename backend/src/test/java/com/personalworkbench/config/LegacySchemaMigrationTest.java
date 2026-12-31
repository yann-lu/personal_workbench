package com.personalworkbench.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 老旧 SQLite 初始化脚本必须先可执行，再由迁移器补列建索引且保留原数据。
 *
 * @author luyan
 */
class LegacySchemaMigrationTest {

    @Test
    void should_start_schema_and_migrate_legacy_inbox_rows_idempotently() throws Exception {
        Path database = Files.createTempFile("workbench-legacy-schema-", ".db");
        try {
            DriverManagerDataSource dataSource = new DriverManagerDataSource("jdbc:sqlite:" + database);
            dataSource.setDriverClassName("org.sqlite.JDBC");
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("""
                    CREATE TABLE `inbox_task` (
                      `id`                   INTEGER      PRIMARY KEY AUTOINCREMENT,
                      `title`                VARCHAR(512) NOT NULL,
                      `done`                 TINYINT      NOT NULL DEFAULT 0,
                      `converted_project_id` BIGINT,
                      `converted_task_id`    BIGINT,
                      `created_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      `updated_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      `deleted`              TINYINT      NOT NULL DEFAULT 0
                    )""");
            jdbc.execute("""
                    CREATE TABLE `learning_track` (
                      `id`         INTEGER PRIMARY KEY AUTOINCREMENT,
                      `name`       VARCHAR(128) NOT NULL,
                      `summary`    VARCHAR(512),
                      `task_id`    INTEGER NOT NULL,
                      `local_ref`  VARCHAR(64),
                      `next_step`  VARCHAR(512),
                      `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      `deleted`    TINYINT NOT NULL DEFAULT 0
                    )""");
            jdbc.update("INSERT INTO inbox_task (title, done) VALUES (?, 0)", "历史收件箱样本");
            jdbc.update("INSERT INTO learning_track (name, summary, task_id, local_ref, next_step)"
                    + " VALUES (?, ?, ?, ?, ?)", "历史学习进度样本", "旧任务派生", 1001L,
                    "notes/legacy.md", "继续旧步骤");

            new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
            SchemaMigrator migrator = new SchemaMigrator(jdbc, new ObjectMapper());
            migrator.run();
            migrator.run();

            List<String> columns = jdbc.query("PRAGMA table_info(`inbox_task`)",
                    (rs, rowNum) -> rs.getString("name"));
            assertTrue(columns.containsAll(List.of("scheduled_date", "category", "completed_at")));
            List<String> indexes = jdbc.query("PRAGMA index_list(`inbox_task`)",
                    (rs, rowNum) -> rs.getString("name"));
            assertTrue(indexes.contains("idx_inbox_task_schedule"));
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM inbox_task WHERE title = ? AND scheduled_date IS NULL"
                            + " AND category IS NULL AND completed_at IS NULL",
                    Integer.class, "历史收件箱样本"));
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM learning_track WHERE name = ? AND next_step = ?",
                    Integer.class, "历史学习进度样本", "继续旧步骤"));
            List<String> tables = jdbc.query("SELECT name FROM sqlite_master WHERE type = 'table'",
                    (rs, rowNum) -> rs.getString("name"));
            assertTrue(tables.containsAll(List.of("learning_plan", "learning_plan_step")));
        } finally {
            Files.deleteIfExists(database);
        }
    }
}
