package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 能力库条目实体（MCP / Skill / Function Calling 统一记录）
 */
@Data
@TableName("capability")
public class Capability {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 类型：mcp / skill / function */
    private String type;

    /** 名称 */
    private String name;

    /** 一句话用途 */
    private String summary;

    /** Markdown 使用笔记 */
    private String description;

    /** 来源链接（文档 / 仓库 / 商店） */
    private String sourceUrl;

    /** 安装命令或配置片段（仅展示与复制，不执行） */
    private String installCommand;

    /** 可安装产物：MCP 配置 JSON / SKILL.md 正文 / function schema */
    private String content;

    /** 类型专属字段 JSON（transport、command、tools、signature 等） */
    private String metaJson;

    /** 标签，逗号分隔 */
    private String tags;

    /** 状态：inbox=待整理 trying=试用中 using=常用 archived=归档 */
    private String status;

    /** 是否收藏：0=否 1=是 */
    private Integer favorite;

    /** 本地导入来源路径 */
    private String sourcePath;

    /** 最近一次安装目标 */
    private String lastInstallTarget;

    /** 最近一次安装时间 */
    private LocalDateTime lastInstalledAt;

    /** 最近一次使用时间 */
    private LocalDateTime lastUsedAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
