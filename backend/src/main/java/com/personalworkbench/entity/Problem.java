package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 刷题记录实体（题库记录 + 错题重刷队列）
 */
@Data
@TableName("problem")
public class Problem {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 题目标题 */
    private String title;

    /** 题目平台：力扣/牛客等自由文本，可空 */
    private String platform;

    /** 题目链接，可空 */
    private String url;

    /** 难度：easy/medium/hard，可空 */
    private String difficulty;

    /** 标签（逗号分隔），可空 */
    private String tags;

    /** 一句话复盘笔记，可空 */
    private String note;

    /** 刷题日期 yyyy-MM-dd */
    private String solvedAt;

    /** 已复盘（重刷）次数 */
    private Integer reviewCount;

    /** 下次重刷日期 yyyy-MM-dd，可空=不进重刷队列 */
    private String nextReviewAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;
}
