-- 可选演示数据（幂等，可重复执行）
USE `workbench`;

-- 演示项目（固定 ID 100）
INSERT INTO `project` (`id`, `name`, `icon`, `color`, `sort`, `archived`)
SELECT 100, '2026 Q4', 'FolderKanban', '#4F46E5', 1024, 0
WHERE NOT EXISTS (SELECT 1 FROM `project` WHERE `id` = 100);

-- 7 个内置字段（固定 ID 101-107，顺序：title/status/priority/assignee/start_date/due_date/description）
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 101, 100, 'title', 'text', NULL, 1, 260, 1, 0 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 101);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 102, 100, 'status', 'select',
  '[{"id":"o1","name":"待办","color":"gray"},{"id":"o2","name":"进行中","color":"blue"},{"id":"o3","name":"已完成","color":"green"}]',
  1, 140, 2, 0 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 102);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 103, 100, 'priority', 'select',
  '[{"id":"o1","name":"紧急","color":"red"},{"id":"o2","name":"高","color":"orange"},{"id":"o3","name":"中","color":"yellow"},{"id":"o4","name":"低","color":"gray"}]',
  1, 140, 3, 0 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 103);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 104, 100, 'assignee', 'member', NULL, 1, 120, 4, 0 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 104);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 105, 100, 'start_date', 'date', NULL, 1, 150, 5, 1 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 105);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 106, 100, 'due_date', 'date', NULL, 1, 150, 6, 0 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 106);
INSERT INTO `field` (`id`, `project_id`, `name`, `type`, `options_json`, `is_builtin`, `width`, `sort`, `hidden_default`)
SELECT 107, 100, 'description', 'longtext', NULL, 1, 200, 7, 1 WHERE NOT EXISTS (SELECT 1 FROM `field` WHERE `id` = 107);

-- 默认表格视图
INSERT INTO `view` (`id`, `project_id`, `name`, `type`, `config_json`, `sort`)
SELECT 200, 100, '表格', 'table',
  '{"groupBy":"102","groupCollapsed":[],"sorts":[],"filters":{"conjunction":"and","conditions":[]},"visibleFields":[],"fieldWidths":{},"board":{"groupFieldId":"102","cardFields":["103","106"]},"density":"comfortable"}',
  1
WHERE NOT EXISTS (SELECT 1 FROM `view` WHERE `id` = 200);

-- 8 个示例任务
INSERT INTO `task` (`id`, `project_id`, `title`, `sort`, `created_at`, `updated_at`)
SELECT t.id, 100, t.title, t.sort, NOW(), NOW()
FROM (
  SELECT 301 AS id, '完成产品需求评审' AS title, 1024 AS sort
  UNION ALL SELECT 302, '搭建 Spring Boot 后端骨架', 2048
  UNION ALL SELECT 303, '设计数据库表结构', 3072
  UNION ALL SELECT 304, '实现登录与 JWT 鉴权', 4096
  UNION ALL SELECT 305, '开发表格视图渲染引擎', 5120
  UNION ALL SELECT 306, '对接图片上传接口', 6144
  UNION ALL SELECT 307, '编写一键部署脚本', 7168
  UNION ALL SELECT 308, '视觉走查与动效打磨', 8192
) t
WHERE NOT EXISTS (SELECT 1 FROM `task` WHERE `id` = t.id);

-- 字段值：status(102) / priority(103) / assignee(104) / start_date(105) / due_date(106)
INSERT INTO `task_field_value` (`task_id`, `field_id`, `value_option_ids`, `value_text`, `value_date`)
SELECT v.task_id, v.field_id, v.opt, v.txt, v.dt
FROM (
  SELECT 301 AS task_id, 102 AS field_id, 'o3' AS opt, CAST(NULL AS CHAR) AS txt, CAST(NULL AS DATETIME) AS dt
  UNION ALL SELECT 301, 103, 'o2', NULL, NULL
  UNION ALL SELECT 302, 102, 'o2', NULL, NULL
  UNION ALL SELECT 302, 103, 'o1', NULL, NULL
  UNION ALL SELECT 302, 104, NULL, 'admin', NULL
  UNION ALL SELECT 303, 102, 'o3', NULL, NULL
  UNION ALL SELECT 303, 103, 'o3', NULL, NULL
  UNION ALL SELECT 304, 102, 'o2', NULL, NULL
  UNION ALL SELECT 304, 103, 'o2', NULL, NULL
  UNION ALL SELECT 304, 106, NULL, NULL, '2026-10-09 00:00:00'
  UNION ALL SELECT 305, 102, 'o1', NULL, NULL
  UNION ALL SELECT 305, 103, 'o2', NULL, NULL
  UNION ALL SELECT 305, 106, NULL, NULL, '2026-10-16 00:00:00'
  UNION ALL SELECT 306, 102, 'o1', NULL, NULL
  UNION ALL SELECT 306, 103, 'o3', NULL, NULL
  UNION ALL SELECT 306, 106, NULL, NULL, '2026-10-20 00:00:00'
  UNION ALL SELECT 307, 102, 'o1', NULL, NULL
  UNION ALL SELECT 307, 103, 'o4', NULL, NULL
  UNION ALL SELECT 307, 106, NULL, NULL, '2026-10-28 00:00:00'
  UNION ALL SELECT 308, 102, 'o1', NULL, NULL
  UNION ALL SELECT 308, 103, 'o3', NULL, NULL
  UNION ALL SELECT 308, 106, NULL, NULL, '2026-10-30 00:00:00'
) v
WHERE NOT EXISTS (
  SELECT 1 FROM `task_field_value` x WHERE x.task_id = v.task_id AND x.field_id = v.field_id
);
