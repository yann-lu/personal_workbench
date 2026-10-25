package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 任务转盘实体（保存的转盘配置：一组参与随机抽取的任务）
 */
@Data
@TableName("wheel")
public class Wheel {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 转盘名称 */
    private String name;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
