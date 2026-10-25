package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 复盘日记/周报条目（同 kind + entry_date 唯一，保存即覆盖）
 */
@Data
@TableName("journal_entry")
public class JournalEntry {

    /** 主键，自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 条目类型：daily=日记 weekly=周报 */
    private String kind;

    /** 条目日期 yyyy-MM-dd：日记=当天，周报=所在周的周一 */
    private String entryDate;

    /** 标题，可空 */
    private String title;

    /** Markdown 正文 */
    private String content;

    /** 每日评估：产出 1-4，可空 */
    private Integer impact;

    /** 每日评估：状态 1-3，可空 */
    private Integer energy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除：0=未删除 1=已删除 */
    @TableLogic
    private Integer deleted;
}
