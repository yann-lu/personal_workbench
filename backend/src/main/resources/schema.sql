-- 个人工作台 SQLite 建表脚本（应用启动时自动执行，幂等）

-- 用户（单人预留）
CREATE TABLE IF NOT EXISTS `user` (
  `id`            INTEGER      PRIMARY KEY AUTOINCREMENT,
  `username`      VARCHAR(64)  NOT NULL,
  `password_hash` VARCHAR(128) NOT NULL,
  `nickname`      VARCHAR(64),
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (`username`)
);

-- 项目
CREATE TABLE IF NOT EXISTS `project` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `name`       VARCHAR(128) NOT NULL,
  `icon`       VARCHAR(32),
  `color`      VARCHAR(16),
  `sort`       INT          NOT NULL DEFAULT 0,
  `archived`   TINYINT      NOT NULL DEFAULT 0,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_project_archived` ON `project` (`archived`);

-- 字段定义（项目级）
CREATE TABLE IF NOT EXISTS `field` (
  `id`             INTEGER      PRIMARY KEY AUTOINCREMENT,
  `project_id`     BIGINT       NOT NULL,
  `name`           VARCHAR(64)  NOT NULL,
  `type`           VARCHAR(16)  NOT NULL,
  `options_json`   TEXT,
  `is_builtin`     TINYINT      NOT NULL DEFAULT 0,
  `width`          INT          NOT NULL DEFAULT 160,
  `sort`           INT          NOT NULL DEFAULT 0,
  `hidden_default` TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_field_project` ON `field` (`project_id`);

-- 任务
-- 分数排序：初始整数（步长 1024），拖拽取中点，需高精度故用 DECIMAL 而非 REAL
CREATE TABLE IF NOT EXISTS `task` (
  `id`          INTEGER        PRIMARY KEY AUTOINCREMENT,
  `project_id`  BIGINT         NOT NULL,
  -- 父任务 ID，NULL=顶层任务
  `parent_id`   BIGINT,
  `title`       VARCHAR(512)   NOT NULL,
  `sort`        DECIMAL(32,16) NOT NULL DEFAULT 0,
  `created_at`  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
  -- 重复规则：daily/weekly/monthly，NULL=不重复
  `repeat_rule` VARCHAR(32),
  -- 完成时间，状态变已完成时写入
  `done_at`     DATETIME,
  `deleted`     TINYINT        NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_task_project_sort` ON `task` (`project_id`, `deleted`, `sort`);
-- idx_task_parent 由 SchemaMigrator 在 parent_id 列补齐后创建：存量库 task 表已存在时
-- CREATE INDEX 会先于列迁移执行而报 "no such column"，故不放在本脚本中
CREATE INDEX IF NOT EXISTS `idx_task_done_at` ON `task` (`done_at`);

-- 动态字段值
CREATE TABLE IF NOT EXISTS `task_field_value` (
  `id`               INTEGER         PRIMARY KEY AUTOINCREMENT,
  `task_id`          BIGINT          NOT NULL,
  `field_id`         BIGINT          NOT NULL,
  `value_text`       TEXT,
  `value_number`     DECIMAL(20, 4),
  `value_option_ids` VARCHAR(512),
  `value_date`       DATETIME,
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (`task_id`, `field_id`)
);
CREATE INDEX IF NOT EXISTS `idx_tfv_task` ON `task_field_value` (`task_id`);
CREATE INDEX IF NOT EXISTS `idx_tfv_field_option` ON `task_field_value` (`field_id`, `value_option_ids`);
CREATE INDEX IF NOT EXISTS `idx_tfv_field_date` ON `task_field_value` (`field_id`, `value_date`);

-- 任务详情（1:1）
CREATE TABLE IF NOT EXISTS `task_content` (
  `task_id`    BIGINT   NOT NULL,
  `markdown`   TEXT     NOT NULL,
  `version`    INT      NOT NULL DEFAULT 0,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`task_id`)
);

-- 视图
CREATE TABLE IF NOT EXISTS `view` (
  `id`          INTEGER      PRIMARY KEY AUTOINCREMENT,
  `project_id`  BIGINT       NOT NULL,
  `name`        VARCHAR(64)  NOT NULL,
  `type`        VARCHAR(16)  NOT NULL DEFAULT 'table',
  `config_json` TEXT,
  `sort`        INT          NOT NULL DEFAULT 0,
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS `idx_view_project` ON `view` (`project_id`);

-- 附件
CREATE TABLE IF NOT EXISTS `attachment` (
  `id`            INTEGER       PRIMARY KEY AUTOINCREMENT,
  `task_id`       BIGINT,
  `original_name` VARCHAR(255)  NOT NULL,
  `stored_path`   VARCHAR(512)  NOT NULL,
  `mime`          VARCHAR(64)   NOT NULL,
  `size_bytes`    BIGINT        NOT NULL,
  `width`         INT,
  `height`        INT,
  `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS `idx_attachment_task` ON `attachment` (`task_id`);

-- 收件箱任务（快速记录，后续可转换为正式项目/任务；converted_* 记录转换目标）
CREATE TABLE IF NOT EXISTS `inbox_task` (
  `id`                   INTEGER      PRIMARY KEY AUTOINCREMENT,
  `title`                VARCHAR(512) NOT NULL,
  `done`                 TINYINT      NOT NULL DEFAULT 0,
  `converted_project_id` BIGINT,
  `converted_task_id`    BIGINT,
  `scheduled_date`       VARCHAR(10),
  `category`             VARCHAR(16),
  `completed_at`         DATETIME,
  `created_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`              TINYINT      NOT NULL DEFAULT 0
);
-- idx_inbox_task_schedule 由 SchemaMigrator 在补列后创建，避免存量库先建索引时报 no such column

-- 每日计划（定时任务 9:00/19:00 生成：早上挑选任务并钉截止日期，晚上聚焦与统计）
-- kind：morning / evening；plan_date：yyyy-MM-dd；content：JSON（结构见 ReminderService）
-- UNIQUE(kind, plan_date)：同一天同一类计划只保留一份，重算走 upsert
CREATE TABLE IF NOT EXISTS `daily_plan` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `kind`       VARCHAR(16)  NOT NULL,
  `plan_date`  VARCHAR(10)  NOT NULL,
  `content`    TEXT         NOT NULL,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS `uq_daily_plan_kind_date` ON `daily_plan` (`kind`, `plan_date`);


-- 能力库（MCP / Skill / Function Calling 的个人收藏与使用笔记）
-- type：mcp / skill / function；status：inbox=待整理 trying=试用中 using=常用 archived=归档
-- meta_json：类型专属字段（传输方式、命令、签名等）；tags：逗号分隔
-- content：可安装产物（MCP 配置 JSON / SKILL.md 正文 / function schema）；source_path：本地导入来源
CREATE TABLE IF NOT EXISTS `capability` (
  `id`                  INTEGER      PRIMARY KEY AUTOINCREMENT,
  `type`                VARCHAR(16)  NOT NULL,
  `name`                VARCHAR(128) NOT NULL,
  `summary`             VARCHAR(256),
  `description`         TEXT,
  `source_url`          VARCHAR(512),
  `install_command`     VARCHAR(1024),
  `content`             TEXT,
  `meta_json`           TEXT,
  `tags`                VARCHAR(256),
  `status`              VARCHAR(16)  NOT NULL DEFAULT 'inbox',
  `favorite`            TINYINT      NOT NULL DEFAULT 0,
  `source_path`         VARCHAR(512),
  `last_install_target` VARCHAR(64),
  `last_installed_at`   DATETIME,
  `last_used_at`        DATETIME,
  `created_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`             TINYINT      NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_capability_type_status` ON `capability` (`type`, `status`);

-- 需求模板元数据复用现有 task，正文仍保存在 task_content。
CREATE TABLE IF NOT EXISTS `requirement` (
  `task_id` INTEGER PRIMARY KEY,
  `next_step` VARCHAR(512),
  `external_url` VARCHAR(512),
  `external_url_norm` VARCHAR(512),
  `local_ref` VARCHAR(64),
  `idempotency_key` VARCHAR(64),
  `content_fingerprint` VARCHAR(64),
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS `issue_record` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
  `title` VARCHAR(128) NOT NULL,
  `occurred_at` DATETIME,
  `system_name` VARCHAR(128),
  `environment` VARCHAR(64),
  `symptom` TEXT,
  `impact` TEXT,
  `steps` TEXT,
  `root_cause` TEXT,
  `resolution` TEXT,
  `review_action` TEXT,
  `status` VARCHAR(16) NOT NULL DEFAULT 'investigating',
  `task_id` INTEGER,
  `local_ref` VARCHAR(64),
  `idempotency_key` VARCHAR(64),
  `occurrence_count` INT NOT NULL DEFAULT 1,
  `last_seen_at` DATETIME,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_issue_record_filter` ON `issue_record` (`status`, `system_name`, `occurred_at`);
CREATE INDEX IF NOT EXISTS `idx_issue_record_task` ON `issue_record` (`task_id`);
-- uq_issue_idempotency_key 由 SchemaMigrator 在存量库补列后创建

-- AI 助手专用 API 令牌（仅存哈希；明文仅在创建时返回一次）
CREATE TABLE IF NOT EXISTS `ai_api_token` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
  `name` VARCHAR(64) NOT NULL,
  `token_prefix` VARCHAR(16) NOT NULL,
  `token_hash` VARCHAR(128) NOT NULL,
  `scopes` VARCHAR(128),
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `revoked_at` DATETIME,
  `last_used_at` DATETIME
);
CREATE UNIQUE INDEX IF NOT EXISTS `uq_ai_api_token_hash` ON `ai_api_token` (`token_hash`);

-- 问题处理时间线（追加式，不覆盖历史）
CREATE TABLE IF NOT EXISTS `issue_timeline` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
  `issue_id` INTEGER NOT NULL,
  `kind` VARCHAR(32) NOT NULL,
  `content` TEXT NOT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS `idx_issue_timeline_issue` ON `issue_timeline` (`issue_id`, `created_at`);

-- 云端资源保存链接（http/https）或通用文本内容（令牌、命令等）；本地路径留在桌面端。
CREATE TABLE IF NOT EXISTS `resource_link` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT,
  `name` VARCHAR(128) NOT NULL,
  `url` VARCHAR(2048) NOT NULL,
  `description` VARCHAR(512),
  `category` VARCHAR(64),
  `tags` VARCHAR(256),
  `project_id` INTEGER,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_resource_link_project` ON `resource_link` (`project_id`);

-- 学习关联：只引用既有任务和不透明的本地笔记标识，不复制任务或笔记正文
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
);
CREATE INDEX IF NOT EXISTS `idx_learning_track_task` ON `learning_track` (`task_id`);

-- 一句话学习计划：AI 预览确认后保存；不关联项目/任务，不向今日任务灌入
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
);
CREATE INDEX IF NOT EXISTS `idx_learning_plan_updated` ON `learning_plan` (`deleted`, `updated_at`);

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
);
CREATE INDEX IF NOT EXISTS `idx_learning_plan_step_plan` ON `learning_plan_step` (`plan_id`, `sort_order`);

-- TraceBot 入口配置：仅保存公开 HTTPS 入口，不保存密钥
CREATE TABLE IF NOT EXISTS `tracebot_config` (
  `id` INTEGER PRIMARY KEY,
  `entry_url` VARCHAR(512),
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- TraceBot 人工回填记录：幂等键防止重复写入时间线/状态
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
);
CREATE UNIQUE INDEX IF NOT EXISTS `uq_issue_tracebot_key` ON `issue_tracebot_record` (`idempotency_key`);
CREATE INDEX IF NOT EXISTS `idx_issue_tracebot_issue` ON `issue_tracebot_record` (`issue_id`, `created_at`);
