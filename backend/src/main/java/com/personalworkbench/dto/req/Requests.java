package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public final class Requests {

    private Requests() {
    }

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password) {
    }

    public record ProjectCreateRequest(
            @NotBlank String name,
            String icon,
            String color) {
    }

    public record ProjectUpdateRequest(
            @NotBlank String name,
            String icon,
            String color) {
    }

    public record ArchiveRequest(
            @NotNull Boolean archived) {
    }

    public record FieldCreateRequest(
            @NotBlank String name,
            @NotBlank String type,
            List<Map<String, String>> options,
            Integer width) {
    }

    public record FieldUpdateRequest(
            String name,
            List<Map<String, String>> options,
            Integer width) {
    }

    public record FieldMoveRequest(
            Long afterFieldId) {
    }

    public record TaskCreateRequest(
            @NotBlank String title,
            Long afterTaskId,
            Long parentId) {
    }

    public record TaskUpdateRequest(
            @NotBlank String title) {
    }

    public record MoveTaskRequest(
            @NotNull Long taskId,
            @NotNull Long projectId,
            Long afterTaskId,
            Long groupFieldId,
            Object groupValue) {
    }

    public record FieldValuePatchRequest(
            Object value) {
    }

    public record ContentSaveRequest(
            @NotNull String markdown,
            @NotNull Integer expectedVersion) {
    }

    public record ViewCreateRequest(
            @NotBlank String name,
            @NotBlank String type,
            Object config) {
    }

    public record ViewUpdateRequest(
            String name,
            Object config) {
    }

    /**
     * 番茄钟开始请求
     *
     * @param taskId         可选关联任务 ID，为空表示不关联任务
     * @param mode           计时模式：1=正计时 2=倒计时
     * @param plannedSeconds 倒计时目标时长（秒）；正计时可空，倒计时必填且大于 0 且不超过 24 小时（校验在 Service）
     */
    public record PomodoroStartRequest(
            Long taskId,
            @NotNull Integer mode,
            Long plannedSeconds) {
    }

    /**
     * 番茄钟结束请求
     *
     * @param status 结束方式：2=完成 3=中断
     */
    public record PomodoroFinishRequest(
            @NotNull Integer status) {
    }

    /**
     * 手动补录番茄钟请求（不经计时器，直接落一条已完成会话）
     *
     * @param taskId          关联任务 ID，可空=未关联
     * @param startedAt       开始时间，yyyy-MM-dd HH:mm 或 ISO（yyyy-MM-ddTHH:mm），不能晚于当前时间
     * @param durationMinutes 专注时长（分钟），1-1440
     */
    public record PomodoroManualCreateRequest(
            Long taskId,
            @NotBlank String startedAt,
            @NotNull Integer durationMinutes) {
    }

    /**
     * 收件箱新建捕获物请求
     *
     * @param title 捕获物标题，不能为空
     */
    public record InboxCreateRequest(
            @NotBlank String title) {
    }

    /**
     * 收件箱捕获物重命名请求
     *
     * @param title 新标题，不能为空
     */
    public record InboxRenameRequest(
            @NotBlank String title) {
    }

    /**
     * 收件箱捕获物转任务请求
     *
     * @param projectId 目标项目 ID，必须存在且未归档
     */
    public record InboxConvertRequest(
            @NotNull Long projectId) {
    }

    /**
     * 任务重复规则设置请求
     *
     * @param rule 重复规则：daily=每天、weekly=每周、monthly=每月；null 或空白=清除重复
     */
    public record RepeatRuleRequest(String rule) {
    }

    /**
     * 复盘日记/周报保存（upsert）请求
     *
     * @param kind      条目类型：daily=日记 weekly=周报
     * @param entryDate 条目日期 yyyy-MM-dd：日记=当天，周报=所在周的周一；同 kind+日期覆盖保存
     * @param title     标题，可空
     * @param content   Markdown 正文，不能为空
     */
    public record JournalUpsertRequest(
            @NotBlank String kind,
            @NotBlank String entryDate,
            String title,
            @NotBlank String content,
            Integer impact,
            Integer energy) {
    }

    /**
     * 创建习惯请求
     *
     * @param name  习惯名称，trim 后不能为空
     * @param color 颜色标识：gray/red/orange/amber/green/teal/blue/purple，缺省 gray
     */
    public record HabitCreateRequest(
            @NotBlank String name,
            String color) {
    }

    /**
     * 习惯打卡/取消请求
     *
     * @param date 打卡日期 yyyy-MM-dd（当天或回溯日期）
     */
    public record HabitToggleRequest(
            @NotBlank String date) {
    }

    /**
     * 习惯打卡请求（upsert 幂等）
     *
     * @param date      打卡日期 yyyy-MM-dd（当天或回溯日期）
     * @param status    done=完成，skip=跳过（生病等，不断连击）
     * @param intensity 完成强度 1-5，可空
     */
    public record HabitCheckinRequest(
            @NotBlank String date,
            @NotBlank String status,
            Integer intensity) {
    }

    /**
     * 创建刷题记录请求
     *
     * @param title        题目标题，trim 后不能为空
     * @param platform     题目平台（力扣/牛客等自由文本），可空
     * @param url          题目链接，可空
     * @param difficulty   难度：easy/medium/hard，可空
     * @param tags         标签（逗号分隔），可空
     * @param note         一句话复盘笔记，可空
     * @param solvedAt     刷题日期 yyyy-MM-dd，缺省今天
     * @param nextReviewAt 下次重刷日期 yyyy-MM-dd，可空=不进重刷队列
     */
    public record ProblemCreateRequest(
            @NotBlank String title,
            String platform,
            String url,
            String difficulty,
            String tags,
            String note,
            String solvedAt,
            String nextReviewAt) {
    }

    /**
     * 更新刷题记录请求（全量更新语义：前端表单永远传全字段，可空字段透传清空；solvedAt 必填）
     *
     * @param title        题目标题，trim 后不能为空
     * @param platform     题目平台（力扣/牛客等自由文本），可空
     * @param url          题目链接，可空
     * @param difficulty   难度：easy/medium/hard，可空
     * @param tags         标签（逗号分隔），可空
     * @param note         一句话复盘笔记，可空
     * @param solvedAt     刷题日期 yyyy-MM-dd，必填（全量更新语义，不做缺省）
     * @param nextReviewAt 下次重刷日期 yyyy-MM-dd，可空=不进重刷队列
     */
    public record ProblemUpdateRequest(
            @NotBlank String title,
            String platform,
            String url,
            String difficulty,
            String tags,
            String note,
            String solvedAt,
            String nextReviewAt) {
    }

    /**
     * 创建求职投递记录请求
     *
     * @param company   公司名称，trim 后不能为空
     * @param position  岗位名称，可空
     * @param stage     当前阶段：applied=投递中 written=笔试 first=一面 second=二面 third=三面 hr=HR面 offer=Offer closed=已结束，缺省 applied
     * @param appliedAt 投递日期 yyyy-MM-dd，缺省今天
     * @param note      备注（最近进展/面经要点），可空
     */
    public record JobCreateRequest(
            @NotBlank String company,
            String position,
            String stage,
            String appliedAt,
            String note) {
    }

    /**
     * 更新求职投递记录请求（全量更新语义：前端永远传全字段，可空字段透传清空；拖拽换阶段同样传全量卡片数据）
     *
     * @param company   公司名称，trim 后不能为空
     * @param position  岗位名称，可空
     * @param stage     当前阶段：applied=投递中 written=笔试 first=一面 second=二面 third=三面 hr=HR面 offer=Offer closed=已结束，缺省 applied
     * @param appliedAt 投递日期 yyyy-MM-dd，可空=清空投递日期
     * @param note      备注（最近进展/面经要点），可空=清空备注
     */
    public record JobUpdateRequest(
            @NotBlank String company,
            String position,
            String stage,
            String appliedAt,
            String note) {
    }

    /**
     * 创建转盘请求
     *
     * @param name 转盘名称，trim 后不能为空
     */
    public record WheelCreateRequest(
            @NotBlank String name) {
    }

    /**
     * 重命名转盘请求
     *
     * @param name 转盘名称，trim 后不能为空
     */
    public record WheelRenameRequest(
            @NotBlank String name) {
    }

    /**
     * 替换转盘参与任务请求（全量替换语义：以 taskIds 顺序为准，空列表=清空转盘）
     *
     * @param taskIds 参与任务 ID 列表（去重保序），最多 24 个
     */
    public record WheelItemsRequest(
            List<Long> taskIds) {
    }
}
