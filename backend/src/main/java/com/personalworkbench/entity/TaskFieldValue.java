package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("task_field_value")
public class TaskFieldValue {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long taskId;

    private Long fieldId;

    private String valueText;

    private BigDecimal valueNumber;

    private String valueOptionIds;

    private LocalDateTime valueDate;

    private LocalDateTime updatedAt;
}
