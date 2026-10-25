package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 求职投递记录实体（面试进度看板卡片）
 */
@Data
@TableName("job_application")
public class JobApplication {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 公司名称 */
    private String company;

    /** 岗位名称 */
    private String position;

    /** 当前阶段：applied=投递中 written=笔试 first=一面 second=二面 third=三面 hr=HR面 offer=Offer closed=已结束 */
    private String stage;

    /** 投递日期 yyyy-MM-dd，可空 */
    private String appliedAt;

    /** 备注（最近进展/面经要点） */
    private String note;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
