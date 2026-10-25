package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 习惯打卡记录实体（habit_id + checkin_date 唯一，取消打卡即物理删记录）
 */
@Data
@TableName("habit_checkin")
public class HabitCheckin {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属习惯 ID */
    private Long habitId;

    /** 打卡日期，格式 yyyy-MM-dd */
    private String checkinDate;

    /** 打卡状态：done=完成，skip=跳过（生病等，不断连击） */
    private String status;

    /** 完成强度 1-5，可空 */
    private Integer intensity;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
