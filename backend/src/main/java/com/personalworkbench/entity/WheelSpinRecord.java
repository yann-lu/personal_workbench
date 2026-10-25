package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 转盘抽取记录实体（每次 spin 一条；标题与参与列表存抽取时刻快照）
 */
@Data
@TableName("wheel_spin_record")
public class WheelSpinRecord {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属转盘 ID */
    private Long wheelId;

    /** 抽中任务 ID（抽取时刻） */
    private Long taskId;

    /** 抽中任务标题快照 */
    private String taskTitle;

    /** 抽取时参与任务数 */
    private Integer itemCount;

    /** 抽取时参与任务标题快照，JSON 数组 */
    private String itemsJson;

    /** 抽取时间 */
    private LocalDateTime createdAt;
}
