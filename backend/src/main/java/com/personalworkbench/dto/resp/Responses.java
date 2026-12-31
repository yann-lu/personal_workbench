package com.personalworkbench.dto.resp;

import lombok.AllArgsConstructor;
import lombok.Data;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Responses {

    private Responses() {
    }

    @Data
    @AllArgsConstructor
    public static class UserVO {
        private Long id;
        private String username;
        private String nickname;
    }

    @Data
    @AllArgsConstructor
    public static class LoginResponse {
        private String token;
        private UserVO user;
    }

    @Data
    @AllArgsConstructor
    public static class FieldVO {
        private Long id;
        private Long projectId;
        private String name;
        private String type;
        @com.fasterxml.jackson.annotation.JsonRawValue
        private String optionsJson;
        private Integer isBuiltin;
        private Integer width;
        private Integer sort;
        private Integer hiddenDefault;
    }

        @Data
        @AllArgsConstructor
        public static class ViewVO {
            private Long id;
            private Long projectId;
            private String name;
            private String type;
            @com.fasterxml.jackson.annotation.JsonRawValue
            private String configJson;
            private Integer sort;
            private java.time.LocalDateTime createdAt;
        }

    @Data
    @AllArgsConstructor
    public static class TaskRowVO {
        private Long id;
        private Long projectId;
        /** 父任务 ID，NULL=顶层任务 */
        private Long parentId;
        private String title;
        private BigDecimal sort;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private Boolean hasContent;
        private Map<String, Object> values;
        /** 重复规则：daily/weekly/monthly，NULL=不重复 */
        private String repeatRule;

        public static TaskRowVO of(com.personalworkbench.entity.Task task, boolean hasContent,
                                   Map<String, Object> values) {
            return new TaskRowVO(task.getId(), task.getProjectId(), task.getParentId(),
                    task.getTitle(), task.getSort(),
                    task.getCreatedAt(), task.getUpdatedAt(), hasContent, new LinkedHashMap<>(values),
                    task.getRepeatRule());
        }
    }

    @Data
    @AllArgsConstructor
    public static class TaskListResponse {
        private List<TaskRowVO> tasks;
    }

    /**
     * 字段值更新响应
     *
     * @param fieldId       字段 ID（字符串形式）
     * @param value         归一化后的字段值
     * @param spawnedTaskId 完成重复任务时派生的下一期任务 ID，未派生为 null
     */
    @Data
    @AllArgsConstructor
    public static class FieldValuePatchResponse {
        private String fieldId;
        private Object value;
        /** 完成重复任务时派生的下一期任务 ID，未派生为 null */
        private Long spawnedTaskId;
    }

    @Data
    @AllArgsConstructor
    public static class ContentVO {
        private String markdown;
        private Integer version;
        private LocalDateTime updatedAt;
    }

    @Data
    @AllArgsConstructor
    public static class FileUploadVO {
        private String url;
        private String name;
        private Integer width;
        private Integer height;
        private Long size;
        private String mime;
    }

    /**
     * 收件箱捕获物条目
     *
     * @param id                 捕获物 ID
     * @param title              捕获物标题
     * @param done               是否已处理：true=已转任务或已处理
     * @param convertedProjectId 转换目标项目 ID，未转换为 null
     * @param convertedTaskId    转换生成的任务 ID，未转换为 null
     * @param createdAt          创建时间，序列化格式与现有 VO 的 LocalDateTime 一致（yyyy-MM-dd'T'HH:mm:ssXXX，Asia/Shanghai）
     */
    public record InboxItemVO(
            Long id,
            String title,
            Boolean done,
            Long convertedProjectId,
            Long convertedTaskId,
            String createdAt) {

        private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
        private static final DateTimeFormatter CREATED_AT_FORMAT =
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

        /** 由实体组装 VO，createdAt 格式对齐 JacksonConfig 对 LocalDateTime 的全局序列化 */
        public static InboxItemVO of(com.personalworkbench.entity.InboxTask item) {
            return new InboxItemVO(item.getId(), item.getTitle(),
                    item.getDone() != null && item.getDone() == 1,
                    item.getConvertedProjectId(), item.getConvertedTaskId(),
                    item.getCreatedAt() == null ? null
                            : item.getCreatedAt().atZone(ZONE).format(CREATED_AT_FORMAT));
        }
    }

    /**
     * 收件箱捕获物转任务结果
     *
     * @param taskId 新建任务 ID
     */
    public record InboxConvertResp(
            Long taskId) {
    }

    /**
     * 今日视图聚合结果（GET /api/today）
     *
     * @param overdue 逾期（截止日期早于今天 0 点）且未完成的任务，按截止时间升序
     * @param today   今日到期（[今天 0 点, 明天 0 点)，Asia/Shanghai）且未完成的任务，按截止时间升序
     */
    public record TodayVO(
            List<TodayTaskVO> overdue,
            List<TodayTaskVO> today,
            List<StandaloneTaskVO> standaloneOverdue,
            List<StandaloneTaskVO> standaloneToday,
            List<StandaloneTaskVO> standaloneUpcoming,
            List<StandaloneTaskVO> standaloneCompleted,
            List<TodayTaskVO> completedProject) {
    }

    /**
     * 今日视图任务条目
     *
     * @param id            任务 ID
     * @param projectId     所属项目 ID
     * @param projectColor  项目颜色（前端色点标识），可空（project.color 本身可空）
     * @param title          任务标题
     * @param statusFieldId  所属项目内置 status 字段 ID（行内完成勾选时 POST 该字段的完成选项）
     * @param doneOptionId   所属项目 status 字段的完成选项 ID（role=done），前端行内完成时 POST 该值
     * @param dueDate        截止日期，格式 yyyy-MM-dd'T'HH:mm:ssXXX（Asia/Shanghai，如 2026-10-04T00:00:00+08:00），与字段值 date 输出一致
     */
    public record TodayTaskVO(
            Long id,
            Long projectId,
            String projectColor,
            String title,
            Long statusFieldId,
            String doneOptionId,
            String todoOptionId,
            String dueDate) {
    }

    /**
     * 无项目的今日独立任务（持久化在既有 inbox_task 表）。
     *
     * @param id           独立任务 ID
     * @param title        标题
     * @param scheduledDate 安排日期 yyyy-MM-dd
     * @param category     可选分类 temp / test / followup
     * @param completed    是否已完成
     * @param completedAt  完成时间 ISO 文本，未完成为 null
     */
    public record StandaloneTaskVO(
            Long id,
            String title,
            String scheduledDate,
            String category,
            Boolean completed,
            String completedAt) {
    }

    /** 独立任务关联项目后的结果 */
    public record StandaloneConvertResp(
            Long taskId,
            Long projectId) {
    }


    /**
     * 每日计划条目（GET /api/daily-plans/today 返回项）
     *
     * @param id          计划 ID
     * @param kind        morning=早上挑选 evening=晚上聚焦与统计
     * @param planDate    计划日期 yyyy-MM-dd
     * @param generatedAt 生成/最近重算时间
     * @param content     计划内容 JSON，结构见 ReminderService
     */
    public record DailyPlanVO(
            Long id,
            String kind,
            String planDate,
            LocalDateTime generatedAt,
            JsonNode content) {
    }

    /**
     * 今日计划（GET /api/daily-plans/today）；计划未生成时对应侧为 null
     */
    public record DailyPlanTodayVO(
            DailyPlanVO morning,
            DailyPlanVO evening) {
    }

    /**
     * 能力库条目（GET /api/capabilities 返回项）
     *
     * @param id                条目 ID
     * @param type              mcp / skill / function
     * @param name              名称
     * @param summary           一句话用途
     * @param description       Markdown 使用笔记
     * @param sourceUrl         来源链接
     * @param installCommand    安装命令/配置片段
     * @param content           可安装产物
     * @param meta              类型专属字段
     * @param tags              标签
     * @param status            inbox / trying / using / archived
     * @param favorite          是否收藏
     * @param sourcePath        本地导入来源路径
     * @param lastInstallTarget 最近一次安装目标
     * @param lastInstalledAt   最近一次安装时间
     * @param lastUsedAt        最近一次使用时间
     * @param createdAt         创建时间
     * @param updatedAt         更新时间
     */
    public record CapabilityVO(
            Long id,
            String type,
            String name,
            String summary,
            String description,
            String sourceUrl,
            String installCommand,
            String content,
            JsonNode meta,
            List<String> tags,
            String status,
            Boolean favorite,
            String sourcePath,
            String lastInstallTarget,
            LocalDateTime lastInstalledAt,
            LocalDateTime lastUsedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    /** 能力库批量导入结果 */
    public record CapabilityImportResult(
            int created,
            int skipped) {
    }
}
