package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收件箱捕获物实体
 */
@Data
@TableName("inbox_task")
public class InboxTask {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 捕获物标题 */
    private String title;

    /** 是否已处理：0=未处理 1=已处理（已转任务或已弃置） */
    private Integer done;

    /** 转换目标项目 ID，未转换为 null */
    private Long convertedProjectId;

    /** 转换生成的任务 ID，未转换为 null */
    private Long convertedTaskId;

    /** 安排日期 yyyy-MM-dd；NULL=未定日期的收件箱捕获物 */
    private String scheduledDate;

    /** 可选的轻量分类：temp=临时、test=测试、followup=跟进 */
    private String category;

    /** 独立任务完成时间；NULL=未完成 */
    private LocalDateTime completedAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
