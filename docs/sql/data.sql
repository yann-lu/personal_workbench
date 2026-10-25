-- 可选演示数据（SQLite，幂等，可重复执行）
-- 用法：sqlite3 backend/data/workbench.db < docs/sql/data.sql
-- 需先让应用完成首次启动建表（或先执行 docs/sql/schema.sql）

INSERT OR IGNORE INTO `project` (`id`, `name`, `icon`, `color`, `sort`, `archived`)
VALUES (100, '2026 Q4', 'FolderKanban', '#4F46E5', 1024, 0);

-- 7 个内置字段（固定 ID 101-107，顺序：title/status/priority/assignee/start_date/due_date/description）
INSERT OR IGNORE INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`) VALUES
(101, 100, 'title', 'text', NULL, 1, 260, 1, 0),
(102, 100, 'status', 'select',
  '[{"id":"o1","name":"待办","color":"gray"},{"id":"o2","name":"进行中","color":"blue"},{"id":"o3","name":"已完成","color":"green"}]',
  1, 140, 2, 0),
(103, 100, 'priority', 'select',
  '[{"id":"o1","name":"紧急","color":"red"},{"id":"o2","name":"高","color":"orange"},{"id":"o3","name":"中","color":"yellow"},{"id":"o4","name":"低","color":"gray"}]',
  1, 140, 3, 0),
(104, 100, 'assignee', 'member', NULL, 1, 120, 4, 0),
(105, 100, 'start_date', 'date', NULL, 1, 150, 5, 1),
(106, 100, 'due_date', 'date', NULL, 1, 150, 6, 0),
(107, 100, 'description', 'longtext', NULL, 1, 200, 7, 1);

-- 默认表格视图
INSERT OR IGNORE INTO `view` (`id`, `project_id`, `name`, `type`, `config_json`, `sort`)
VALUES (200, 100, '表格', 'table',
  '{"groupBy":"102","groupCollapsed":[],"sorts":[],"filters":{"conjunction":"and","conditions":[]},"visibleFields":[],"fieldWidths":{},"board":{"groupFieldId":"102","cardFields":["103","106"]},"density":"comfortable"}',
  1);

-- 8 个示例任务
INSERT OR IGNORE INTO `task` (`id`, `project_id`, `title`, `sort`, `created_at`, `updated_at`) VALUES
(301, 100, '完成产品需求评审', 1024, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(302, 100, '搭建 Spring Boot 后端骨架', 2048, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(303, 100, '设计数据库表结构', 3072, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(304, 100, '实现登录与 JWT 鉴权', 4096, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(305, 100, '开发表格视图渲染引擎', 5120, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(306, 100, '对接图片上传接口', 6144, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(307, 100, '编写一键部署脚本', 7168, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(308, 100, '视觉走查与动效打磨', 8192, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- 字段值：status(102) / priority(103) / assignee(104) / start_date(105) / due_date(106)
INSERT OR IGNORE INTO `task_field_value` (`task_id`, `field_id`, `value_option_ids`, `value_text`, `value_date`) VALUES
(301, 102, 'o3', NULL, NULL),
(301, 103, 'o2', NULL, NULL),
(302, 102, 'o2', NULL, NULL),
(302, 103, 'o1', NULL, NULL),
(302, 104, NULL, 'admin', NULL),
(303, 102, 'o3', NULL, NULL),
(303, 103, 'o3', NULL, NULL),
(304, 102, 'o2', NULL, NULL),
(304, 103, 'o2', NULL, NULL),
(304, 106, NULL, NULL, '2026-10-09 00:00:00'),
(305, 102, 'o1', NULL, NULL),
(305, 103, 'o2', NULL, NULL),
(305, 106, NULL, NULL, '2026-10-16 00:00:00'),
(306, 102, 'o1', NULL, NULL),
(306, 103, 'o3', NULL, NULL),
(306, 106, NULL, NULL, '2026-10-20 00:00:00'),
(307, 102, 'o1', NULL, NULL),
(307, 103, 'o4', NULL, NULL),
(307, 106, NULL, NULL, '2026-10-28 00:00:00'),
(308, 102, 'o1', NULL, NULL),
(308, 103, 'o3', NULL, NULL),
(308, 106, NULL, NULL, '2026-10-30 00:00:00');
