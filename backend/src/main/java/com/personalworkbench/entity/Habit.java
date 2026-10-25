package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 习惯实体（每日打卡项）
 */
@Data
@TableName("habit")
public class Habit {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 习惯名称 */
    private String name;

    /** 颜色标识：gray/red/orange/amber/green/teal/blue/purple */
    private String color;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
