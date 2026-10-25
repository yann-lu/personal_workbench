package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("task")
public class Task {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long projectId;

    /** 父任务 ID，NULL=顶层任务 */
    private Long parentId;

    private String title;

    private BigDecimal sort;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /**
     * 重复规则 daily/weekly/monthly，NULL=不重复
     */
    private String repeatRule;

    /**
     * 完成时间：内置状态变为已完成(o3)时写入，离开完成态清空；重复派生的新任务为 NULL
     */
    private LocalDateTime doneAt;

    @TableLogic
    private Integer deleted;
}
