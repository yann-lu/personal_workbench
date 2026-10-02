-- 个人工作台 建库脚本
-- MySQL 8.x / 9.x，utf8mb4，InnoDB

CREATE DATABASE IF NOT EXISTS `workbench`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE `workbench`;

-- 用户（单人预留）
CREATE TABLE IF NOT EXISTS `user` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `username`      VARCHAR(64)  NOT NULL,
  `password_hash` VARCHAR(128) NOT NULL,
  `nickname`      VARCHAR(64)  DEFAULT NULL,
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_username` (`username`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户';

-- 项目
CREATE TABLE IF NOT EXISTS `project` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `name`       VARCHAR(128) NOT NULL,
  `icon`       VARCHAR(32)  DEFAULT NULL,
  `color`      VARCHAR(16)  DEFAULT NULL,
  `sort`       INT          NOT NULL DEFAULT 0,
  `archived`   TINYINT      NOT NULL DEFAULT 0,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_project_archived` (`archived`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='项目';

-- 字段定义（项目级）
CREATE TABLE IF NOT EXISTS `field` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT,
  `project_id`     BIGINT      NOT NULL,
  `name`           VARCHAR(64) NOT NULL,
  `type`           VARCHAR(16) NOT NULL,
  `options_json`   JSON        DEFAULT NULL,
  `is_builtin`     TINYINT     NOT NULL DEFAULT 0,
  `width`          INT         NOT NULL DEFAULT 160,
  `sort`           INT         NOT NULL DEFAULT 0,
  `hidden_default` TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_field_project` (`project_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='字段定义';

-- 任务
CREATE TABLE IF NOT EXISTS `task` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `project_id` BIGINT       NOT NULL,
  `title`      VARCHAR(512) NOT NULL,
  -- 分数排序：初始整数（步长 1024），拖拽取中点，故用 DECIMAL 而非 BIGINT
  `sort`       DECIMAL(32,16) NOT NULL DEFAULT 0,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted`    TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_task_project_sort` (`project_id`, `deleted`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='任务';

-- 动态字段值
CREATE TABLE IF NOT EXISTS `task_field_value` (
  `id`               BIGINT         NOT NULL AUTO_INCREMENT,
  `task_id`          BIGINT         NOT NULL,
  `field_id`         BIGINT         NOT NULL,
  `value_text`       TEXT           DEFAULT NULL,
  `value_number`     DECIMAL(20, 4) DEFAULT NULL,
  `value_option_ids` VARCHAR(512)   DEFAULT NULL,
  `value_date`       DATETIME       DEFAULT NULL,
  `updated_at`       DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tfv_task_field` (`task_id`, `field_id`),
  KEY `idx_tfv_task` (`task_id`),
  KEY `idx_tfv_field_option` (`field_id`, `value_option_ids`),
  KEY `idx_tfv_field_date` (`field_id`, `value_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='任务动态字段值';

-- 任务详情（1:1）
CREATE TABLE IF NOT EXISTS `task_content` (
  `task_id`    BIGINT   NOT NULL,
  `markdown`   LONGTEXT NOT NULL,
  `version`    INT      NOT NULL DEFAULT 0,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`task_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='任务详情 Markdown';

-- 视图
CREATE TABLE IF NOT EXISTS `view` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT,
  `project_id` BIGINT      NOT NULL,
  `name`       VARCHAR(64) NOT NULL,
  `type`       VARCHAR(16) NOT NULL DEFAULT 'table',
  `config_json` JSON       DEFAULT NULL,
  `sort`       INT         NOT NULL DEFAULT 0,
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_view_project` (`project_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='视图';

-- 附件
CREATE TABLE IF NOT EXISTS `attachment` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `task_id`       BIGINT       DEFAULT NULL,
  `original_name` VARCHAR(255) NOT NULL,
  `stored_path`   VARCHAR(512) NOT NULL,
  `mime`          VARCHAR(64)  NOT NULL,
  `size_bytes`    BIGINT       NOT NULL,
  `width`         INT          DEFAULT NULL,
  `height`        INT          DEFAULT NULL,
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_attachment_task` (`task_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='附件';

-- 默认管理员 admin / admin123（BCrypt）
INSERT INTO `user` (`username`, `password_hash`, `nickname`)
SELECT 'admin', '$2b$10$laaHjq8FcPdOsIb.VZ4DNOiL87hlQ/xa8C2MmTlt5U6RJvqPsSI4S', '管理员'
WHERE NOT EXISTS (SELECT 1 FROM `user` WHERE `username` = 'admin');
