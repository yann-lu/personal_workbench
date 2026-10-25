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

-- 番茄钟计时记录（mode：1=正计时 2=倒计时；status：1=进行中 2=完成 3=中断）
CREATE TABLE IF NOT EXISTS `pomodoro_session` (
  `id`              INTEGER  PRIMARY KEY AUTOINCREMENT,
  `user_id`         BIGINT   NOT NULL,
  `task_id`         BIGINT,
  `mode`            TINYINT  NOT NULL,
  `planned_seconds` BIGINT,
  `started_at`      DATETIME NOT NULL,
  `paused_at`       DATETIME,
  `paused_seconds`  BIGINT   NOT NULL DEFAULT 0,
  `ended_at`        DATETIME,
  `actual_seconds`  BIGINT,
  `status`          TINYINT  NOT NULL DEFAULT 1,
  `created_at`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`         TINYINT  NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS `idx_pomodoro_session_user` ON `pomodoro_session` (`user_id`);
CREATE INDEX IF NOT EXISTS `idx_pomodoro_session_started` ON `pomodoro_session` (`user_id`, `started_at`);

-- 收件箱任务（快速记录，后续可转换为正式项目/任务；converted_* 记录转换目标）
CREATE TABLE IF NOT EXISTS `inbox_task` (
  `id`                   INTEGER      PRIMARY KEY AUTOINCREMENT,
  `title`                VARCHAR(512) NOT NULL,
  `done`                 TINYINT      NOT NULL DEFAULT 0,
  `converted_project_id` BIGINT,
  `converted_task_id`    BIGINT,
  `created_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`              TINYINT      NOT NULL DEFAULT 0
);

-- 复盘日记/周报条目（kind：daily=日记 weekly=周报；entry_date：日记=当天、周报=所在周周一，yyyy-MM-dd；同 kind+日期覆盖保存）
CREATE TABLE IF NOT EXISTS `journal_entry` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `kind`       VARCHAR(16)  NOT NULL DEFAULT 'daily',
  `entry_date` VARCHAR(10)  NOT NULL,
  `title`      VARCHAR(256),
  `content`    TEXT         NOT NULL,
  -- 每日评估：产出 impact（1-4）、状态 energy（1-3），可空
  `impact`     TINYINT,
  `energy`     TINYINT,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS `uq_journal_kind_date` ON `journal_entry` (`kind`, `entry_date`);

-- 习惯（每日打卡项；color 取值同 TagColor 8 色盘：gray/red/orange/amber/green/teal/blue/purple）
CREATE TABLE IF NOT EXISTS `habit` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `name`       VARCHAR(128) NOT NULL,
  `color`      VARCHAR(16)  NOT NULL DEFAULT 'gray',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);

-- 习惯打卡记录（按日一条，checkin_date 为 yyyy-MM-dd；唯一索引保证同习惯同日唯一，toggle 幂等）
CREATE TABLE IF NOT EXISTS `habit_checkin` (
  `id`           INTEGER     PRIMARY KEY AUTOINCREMENT,
  `habit_id`     BIGINT      NOT NULL,
  `checkin_date` VARCHAR(10) NOT NULL,
  `status`       VARCHAR(8)  NOT NULL DEFAULT 'done',
  `intensity`    TINYINT,
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS `uq_habit_checkin` ON `habit_checkin` (`habit_id`, `checkin_date`);

-- 刷题记录（题库 + 错题重刷队列）
-- platform：平台自由文本（力扣/牛客/其他）；difficulty：easy/medium/hard，可空
-- tags：标签逗号分隔；note：一句话复盘笔记
-- solved_at：刷题日期 yyyy-MM-dd；review_count：已复盘次数
-- next_review_at：下次重刷日期 yyyy-MM-dd，可空=不进重刷队列；复盘一次后按固定间隔序列（1/3/7/14/30 天）顺延
CREATE TABLE IF NOT EXISTS `problem` (
  `id`             INTEGER      PRIMARY KEY AUTOINCREMENT,
  `title`          VARCHAR(256) NOT NULL,
  `platform`       VARCHAR(32),
  `url`            VARCHAR(512),
  `difficulty`     VARCHAR(16),
  `tags`           VARCHAR(256),
  `note`           TEXT,
  `solved_at`      VARCHAR(10)  NOT NULL,
  `review_count`   INT          NOT NULL DEFAULT 0,
  `next_review_at` VARCHAR(10),
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`        TINYINT      NOT NULL DEFAULT 0
);

-- 求职投递记录（面试进度看板卡片，前端按 stage 分列）
-- stage：applied=投递中 written=笔试 first=一面 second=二面 third=三面 hr=HR面 offer=Offer closed=已结束
-- applied_at：投递日期 yyyy-MM-dd，可空
CREATE TABLE IF NOT EXISTS `job_application` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `company`    VARCHAR(128) NOT NULL,
  `position`   VARCHAR(128),
  `stage`      VARCHAR(16)  NOT NULL DEFAULT 'applied',
  `applied_at` VARCHAR(10),
  `note`       TEXT,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);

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

-- 任务转盘（保存的转盘配置：一组参与随机抽取的任务，可复用/修改；每次 spin 的结果单独留痕）
CREATE TABLE IF NOT EXISTS `wheel` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `name`       VARCHAR(128) NOT NULL,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0
);

-- 转盘条目（引用 task.id，全量替换式维护；sort 为条目在转盘上的顺序）
CREATE TABLE IF NOT EXISTS `wheel_item` (
  `id`         INTEGER  PRIMARY KEY AUTOINCREMENT,
  `wheel_id`   BIGINT   NOT NULL,
  `task_id`    BIGINT   NOT NULL,
  `sort`       INT      NOT NULL DEFAULT 0,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS `idx_wheel_item_wheel` ON `wheel_item` (`wheel_id`);

-- 转盘抽取记录（每次 spin 一条；task_title / items_json 为抽取时刻快照，任务改名/删除不影响历史）
CREATE TABLE IF NOT EXISTS `wheel_spin_record` (
  `id`         INTEGER      PRIMARY KEY AUTOINCREMENT,
  `wheel_id`   BIGINT       NOT NULL,
  `task_id`    BIGINT       NOT NULL,
  `task_title` VARCHAR(512) NOT NULL,
  `item_count` INT          NOT NULL,
  `items_json` TEXT,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS `idx_wheel_spin_wheel` ON `wheel_spin_record` (`wheel_id`, `created_at`);
