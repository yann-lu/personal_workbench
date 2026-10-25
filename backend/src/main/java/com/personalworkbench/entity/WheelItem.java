package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 转盘条目实体（转盘 × 任务的引用关系，全量替换式维护；任务删除后条目自然失效）
 */
@Data
@TableName("wheel_item")
public class WheelItem {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属转盘 ID */
    private Long wheelId;

    /** 引用的任务 ID */
    private Long taskId;

    /** 条目在转盘上的顺序（0 起） */
    private Integer sort;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
