package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 番茄钟计时记录
 */
@Data
@TableName("pomodoro_session")
public class PomodoroSession {

    /** 主键，自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属用户 */
    private Long userId;

    /** 可选关联任务，可空 */
    private Long taskId;

    /** 计时模式：1=正计时 2=倒计时 */
    private Integer mode;

    /** 倒计时目标时长（秒）；正计时为 null */
    private Long plannedSeconds;

    /** 开始时刻（计时的真源） */
    private LocalDateTime startedAt;

    /** 本次暂停开始时刻；null=未在暂停 */
    private LocalDateTime pausedAt;

    /** 历史暂停累计秒数 */
    private Long pausedSeconds;

    /** 结束时刻；null=进行中 */
    private LocalDateTime endedAt;

    /** 结束时服务端计算的净专注秒数 */
    private Long actualSeconds;

    /** 状态：1=进行中 2=完成 3=中断 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除：0=未删除 1=已删除 */
    @TableLogic
    private Integer deleted;
}
