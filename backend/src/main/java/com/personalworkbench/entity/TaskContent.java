package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_content")
public class TaskContent {

    @TableId
    private Long taskId;

    private String markdown;

    private Integer version;

    private LocalDateTime updatedAt;
}
