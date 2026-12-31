package com.personalworkbench.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.personalworkbench.dto.TaskQuery;
import com.personalworkbench.entity.Task;
import lombok.Data;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface TaskMapper extends BaseMapper<Task> {

    List<Task> selectByViewQuery(@Param("query") TaskQuery query);

    /**
     * 今日视图跨项目查询：截止日期（内置 due_date 字段值）落在 [windowStart, windowEnd) 窗口内的任务行，
     * 按截止时间、任务 sort 升序。完成态（各项目 status 选项 role=done）的过滤不在 SQL 内，
     * 由 TodayService 依据返回的 optionsJson/statusOptionIds 完成。
     * 传参字符串与 value_date 物理存储格式一致（yyyy-MM-dd HH:mm:ss），SQLite 文本比较即等价于时间比较。
     *
     * @param windowStart 窗口起点（含），格式 yyyy-MM-dd HH:mm:ss
     * @param windowEnd   窗口终点（不含），格式 yyyy-MM-dd HH:mm:ss
     */
    List<TodayRow> selectTodayTasks(@Param("windowStart") String windowStart, @Param("windowEnd") String windowEnd);

    /**
     * 今日已完成项目任务：done_at 落在指定自然日窗口内，按项目状态字段与截止日期快照返回，
     * 供今日页展示已完成项并支持撤销。完成态过滤由调用方依据 done_at 与状态共同确认。
     */
    List<TodayRow> selectCompletedTodayTasks(@Param("windowStart") String windowStart,
                                             @Param("windowEnd") String windowEnd);

    /**
     * 今日视图查询结果行（简单 POJO，仅供 selectTodayTasks 结果自动映射；
     * 列别名与属性一一对应，不是 MyBatis-Plus 实体，勿与 @TableLogic 实体混用）。
     */
    @Data
    class TodayRow {
        /** 任务 ID */
        private Long id;
        /** 所属项目 ID */
        private Long projectId;
        /** 任务标题 */
        private String title;
        /** 项目颜色（前端色点标识），可空（project.color 本身可空） */
        private String projectColor;
        /** 所属项目内置 status 字段 ID（前端行内完成勾选时 POST 该字段的 role=done 选项） */
        private Long statusFieldId;
        /** status 字段的 options_json 原文，供按 role=done 判定完成态与取完成选项 ID */
        private String optionsJson;
        /** 截止日期原始存储文本，格式 yyyy-MM-dd HH:mm:ss（Asia/Shanghai 墙上时间）；SQL 已过滤非空 */
        private String valueDate;
        /** 状态字段当前选中项 ID 串（如 "o2"）；null 表示未设置状态（视为未完成） */
        private String statusOptionIds;
    }
}
