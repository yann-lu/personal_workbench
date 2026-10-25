package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 每日计划（同 kind + plan_date 唯一，重算即覆盖）
 */
@Data
@TableName("daily_plan")
public class DailyPlan {

    /** 主键，自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 计划类型：morning=早上挑选 evening=晚上聚焦与统计 */
    private String kind;

    /** 计划日期 yyyy-MM-dd */
    private String planDate;

    /** 计划内容 JSON，结构见 ReminderService */
    private String content;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除：0=未删除 1=已删除 */
    @TableLogic
    private Integer deleted;
}
