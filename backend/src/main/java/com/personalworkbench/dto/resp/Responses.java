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
     * 番茄钟会话信息
     *
     * @param id             会话 ID
     * @param taskId         关联任务 ID，可空
     * @param mode           计时模式：1=正计时 2=倒计时
     * @param plannedSeconds 倒计时目标时长（秒），正计时为 null
     * @param startedAt      开始时刻（计时的真源）
     * @param pausedAt       当前暂停开始时刻，null=未在暂停
     * @param pausedSeconds  历史暂停累计秒数
     * @param endedAt        结束时刻，null=进行中
     * @param actualSeconds  结束时服务端计算的净专注秒数，进行中为 null
     * @param status         状态：1=进行中 2=完成 3=中断
     * @param elapsedSeconds 截至服务器当前时刻的净专注秒数（进行中实时计算、暂停中自然冻结；已结束取 actualSeconds）
     * @param serverNow      服务器当前毫秒时间戳
     */
    public record PomodoroSessionResp(
            Long id,
            Long taskId,
            Integer mode,
            Long plannedSeconds,
            LocalDateTime startedAt,
            LocalDateTime pausedAt,
            Long pausedSeconds,
            LocalDateTime endedAt,
            Long actualSeconds,
            Integer status,
            Long elapsedSeconds,
            Long serverNow) {
    }

    /**
     * 番茄钟会话分页结果
     *
     * @param records 当前页会话列表
     * @param total   总条数
     * @param page    当前页码
     * @param size    每页条数
     */
    public record PomodoroSessionPageResp(
            List<PomodoroSessionResp> records,
            long total,
            long page,
            long size) {
    }

    /**
     * 番茄钟统计页聚合结果（时长类指标只统计 status=2 的完成会话，取 actual_seconds；
     * 中断会话仅计入 interruptedCount，不进任何时长分布）
     *
     * @param range             回显请求的时间范围 key（today/week/month/last30/last90/all）
     * @param rangeStart        范围起始自然日 yyyy-MM-dd（含）；range=all 时为最早记录日期，无记录时为 null
     * @param todaySeconds      今日净专注秒数（与 range 无关，供页头常驻展示）
     * @param todayCount        今日完成会话数（与 range 无关）
     * @param totalSeconds      所选范围内净专注秒数合计
     * @param totalCount        所选范围内完成会话数
     * @param focusDays         所选范围内有完成专注的自然日天数
     * @param interruptedCount  所选范围内中断会话次数
     * @param avgSessionSeconds 范围内单次平均时长（totalSeconds / totalCount，无数据为 0）
     * @param maxSessionSeconds 范围内最长单次时长
     * @param streakCurrent     当前连续专注天数（全历史，今天未专注时从昨天起算）
     * @param streakLongest     历史最长连续专注天数
     * @param allTimeSeconds    全历史净专注秒数合计（与 range 无关）
     * @param allTimeCount      全历史完成会话数（与 range 无关）
     * @param daily             范围内逐日明细，按日期升序，无数据的天补零
     * @param hourDist          0-23 时的时长分布，固定 24 条
     * @param weekdayDist       周一至周日的时长分布，固定 7 条
     * @param projectStats      范围内按项目聚合（经 task→project 映射），按秒数降序
     * @param taskTop           范围内按任务聚合 Top10，task_id 为空的不参与
     */
    public record PomodoroStatsResp(
            String range,
            String rangeStart,
            Long todaySeconds,
            Long todayCount,
            Long totalSeconds,
            Long totalCount,
            Long focusDays,
            Long interruptedCount,
            Long avgSessionSeconds,
            Long maxSessionSeconds,
            Long streakCurrent,
            Long streakLongest,
            Long allTimeSeconds,
            Long allTimeCount,
            List<DailyItem> daily,
            List<HourItem> hourDist,
            List<WeekdayItem> weekdayDist,
            List<ProjectStatItem> projectStats,
            List<TaskTopItem> taskTop) {
    }

    /**
     * 单日聚合项
     *
     * @param date    自然日，格式 yyyy-MM-dd
     * @param seconds 当日净专注秒数合计
     * @param count   当日完成会话数
     */
    public record DailyItem(
            String date,
            Long seconds,
            Long count) {
    }

    /**
     * 单小时聚合项（hourDist 用）
     *
     * @param hour    小时 0-23
     * @param seconds 该小时（按 started_at 归属）净专注秒数合计
     * @param count   该小时完成会话数
     */
    public record HourItem(
            Integer hour,
            Long seconds,
            Long count) {
    }

    /**
     * 单星期聚合项（weekdayDist 用）
     *
     * @param weekday 星期几，1=周一 … 7=周日（DayOfWeek.getValue() 口径）
     * @param seconds 该星期净专注秒数合计
     * @param count   该星期完成会话数
     */
    public record WeekdayItem(
            Integer weekday,
            Long seconds,
            Long count) {
    }

    /**
     * 单项目聚合项（projectStats 用；只回 projectId，项目名由前端补齐）
     *
     * @param projectId 项目 ID
     * @param seconds   该项目范围内净专注秒数合计
     * @param count     该项目范围内完成会话数
     */
    public record ProjectStatItem(
            Long projectId,
            Long seconds,
            Long count) {
    }

    /**
     * 单任务聚合项（只回 taskId，任务名由前端兜底补齐）
     *
     * @param taskId  任务 ID
     * @param seconds 该任务范围内净专注秒数合计
     * @param count   该任务范围内完成会话数
     */
    public record TaskTopItem(
            Long taskId,
            Long seconds,
            Long count) {
    }

    /**
     * 项目维度专注聚合项（GET /api/projects/{pid}/focus-summary）
     *
     * @param taskId  任务 ID
     * @param seconds 该任务全部完成会话的净专注秒数合计（口径与统计页 taskTop 一致：只计 status=2，时长取 actual_seconds）
     * @param count   该任务完成会话数
     */
    public record FocusSummaryVO(
            Long taskId,
            Long seconds,
            Long count) {
    }

    /**
     * 单任务专注聚合结果（GET /api/pomodoros/by-task/{taskId}，只计 status=2 的完成会话）
     *
     * @param totalSeconds 该任务全部完成会话的净专注秒数合计
     * @param count        完成会话数
     * @param sessions     会话明细，按开始时间倒序；字段与分页接口 PomodoroSessionResp 完全一致
     */
    public record TaskFocusVO(
            Long totalSeconds,
            Long count,
            List<PomodoroSessionResp> sessions) {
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
            List<TodayTaskVO> today) {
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
            String dueDate) {
    }

    /**
     * 复盘日记/周报条目列表项（GET /api/journal?kind=&amp;month=，不含正文）
     *
     * @param id        条目 ID
     * @param kind      条目类型：daily=日记 weekly=周报
     * @param entryDate 条目日期 yyyy-MM-dd：日记=当天，周报=所在周的周一
     * @param title     标题，可空
     * @param updatedAt 最后更新时间，序列化格式与现有 VO 的 LocalDateTime 一致
     */
    public record JournalItemVO(
            Long id,
            String kind,
            String entryDate,
            String title,
            LocalDateTime updatedAt) {
    }

    /**
     * 复盘日记/周报条目详情（GET /api/journal/entry/{id} 与 POST /api/journal 的返回值）
     *
     * @param id        条目 ID
     * @param kind      条目类型：daily=日记 weekly=周报
     * @param entryDate 条目日期 yyyy-MM-dd
     * @param title     标题，可空
     * @param content   Markdown 正文
     * @param createdAt 创建时间
     * @param updatedAt 最后更新时间
     */
    public record JournalDetailVO(
            Long id,
            String kind,
            String entryDate,
            String title,
            String content,
            Integer impact,
            Integer energy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {

        /** 由实体组装 VO */
        public static JournalDetailVO of(com.personalworkbench.entity.JournalEntry entry) {
            return new JournalDetailVO(entry.getId(), entry.getKind(), entry.getEntryDate(),
                    entry.getTitle(), entry.getContent(), entry.getImpact(), entry.getEnergy(),
                    entry.getCreatedAt(), entry.getUpdatedAt());
        }
    }

    /**
     * 复盘上下文/周报草稿中的“完成任务”条目
     *
     * @param id           任务 ID
     * @param projectId    所属项目 ID
     * @param title        任务标题
     * @param projectColor 项目颜色（前端色点标识），可空（project.color 本身可空）
     * @param doneAt       完成时间（task.done_at），序列化格式与现有 VO 的 LocalDateTime 一致
     */
    public record JournalTaskVO(
            Long id,
            Long projectId,
            String title,
            String projectColor,
            LocalDateTime doneAt,
            Long parentId,
            String parentTitle) {
    }

    /**
     * 日记页当日上下文（GET /api/journal/context）
     *
     * @param date           查询日期 yyyy-MM-dd
     * @param completedCount 当天完成任务数
     * @param completedTasks 当天完成任务列表，按完成时间升序
     * @param focusSeconds   当日净专注秒数合计（只计 status=2 完成会话，时长取 actual_seconds）
     * @param pomodoroCount  当日完成会话数
     */
    public record JournalContextVO(
            String date,
            Long completedCount,
            List<JournalTaskVO> completedTasks,
            Long focusSeconds,
            Long pomodoroCount,
            Long streak,
            Long weekCount) {
    }

    /**
     * 周报草稿单日聚合项
     *
     * @param date           自然日 yyyy-MM-dd
     * @param focusSeconds   当日净专注秒数合计（只计 status=2 完成会话）
     * @param pomodoroCount  当日完成会话数
     * @param completedCount 当日完成任务数（按 task.done_at 口径）
     */
    public record JournalDayVO(
            String date,
            Long focusSeconds,
            Long pomodoroCount,
            Long completedCount) {
    }

    /**
     * 周报草稿项目分组聚合项
     *
     * @param projectId    项目 ID
     * @param name         项目名（项目已删除时为 null）
     * @param projectColor 项目颜色，可空
     * @param count        本周该项目完成任务数
     */
    public record JournalProjectVO(
            Long projectId,
            String name,
            String projectColor,
            Long count) {
    }

    /**
     * 周报草稿（GET /api/journal/week-draft，前端组装 Markdown 后经 POST /api/journal 保存）
     *
     * @param weekStart      所在周周一 yyyy-MM-dd
     * @param days           周一到周日逐日聚合，按日期升序，无数据的天补零
     * @param completedTasks 本周完成任务列表，按完成时间升序
     * @param projects       本周完成任务按项目分组计数，按 count 降序、projectId 升序
     */
    public record JournalWeekDraftVO(
            String weekStart,
            List<JournalDayVO> days,
            List<JournalTaskVO> completedTasks,
            List<JournalProjectVO> projects) {
    }

    /**
     * 复盘分析聚合（GET /api/journal/analytics）。
     *
     * <p>时间口径与 JournalService 一致：完成任务按 task.done_at、专注按
     * pomodoro_session.started_at（status=2），均为 Asia/Shanghai 自然日窗口。
     *
     * @param range       区间类型：week/month/quarter/year
     * @param start       区间起始日期 yyyy-MM-dd
     * @param end         区间结束日期（不含）yyyy-MM-dd
     * @param kpi         区间 KPI（含上一等长区间对比）
     * @param days         区间逐日聚合（无数据补零），用于趋势图
     * @param yearDays     以区间结束日为终点向前 365 天中有数据的日期，用于年热力图
     * @param weekdayHour  同 365 天窗口内星期×小时番茄会话计数（仅有数据格）
     * @param projects     区间项目榜（专注秒数 + 完成任务数，按专注降序）
     * @param habits       区间习惯打卡汇总
     * @param problems     区间刷题数 + 当前待复习数
     * @param jobs         区间新增投递数 + 当前各阶段计数
     */
    public record AnalyticsVO(
            String range,
            String start,
            String end,
            AnalyticsKpi kpi,
            List<JournalDayVO> days,
            List<AnalyticsDayVO> yearDays,
            List<AnalyticsCellVO> weekdayHour,
            List<AnalyticsProjectVO> projects,
            AnalyticsHabitsVO habits,
            AnalyticsProblemsVO problems,
            AnalyticsJobsVO jobs) {
    }

    /** KPI 汇总及环比（上一等长区间） */
    public record AnalyticsKpi(
            Long completedTasks,
            Long focusSeconds,
            Long pomodoroCount,
            Long activeDays,
            Long avgDailyFocusSeconds,
            AnalyticsBestDayVO bestDay,
            AnalyticsPrevVO prev) {
    }

    /** 区间内专注最长的一天，无专注记录时为 null */
    public record AnalyticsBestDayVO(String date, Long focusSeconds) {
    }

    /** 上一等长区间对比值 */
    public record AnalyticsPrevVO(
            Long completedTasks,
            Long focusSeconds,
            Long pomodoroCount,
            Long activeDays) {
    }

    /** 热力图单日数据 */
    public record AnalyticsDayVO(
            String date,
            Long completedTasks,
            Long focusSeconds) {
    }

    /** 星期×小时矩阵单格：weekday 1=周一 … 7=周日 */
    public record AnalyticsCellVO(
            Integer weekday,
            Integer hour,
            Long value) {
    }

    /** 项目榜单项 */
    public record AnalyticsProjectVO(
            Long projectId,
            String name,
            String color,
            Long focusSeconds,
            Long completedTasks) {
    }

    /** 习惯打卡汇总：rate=打卡总数/(习惯数×天数) */
    public record AnalyticsHabitsVO(
            Long totalHabits,
            Long checkins,
            Double rate,
            List<AnalyticsHabitVO> items) {
    }

    /** 单个习惯区间打卡：rate=打卡天数/区间天数 */
    public record AnalyticsHabitVO(
            Long id,
            String name,
            String color,
            Long checkins,
            Double rate) {
    }

    /** 刷题：solved=区间新刷，dueReview=当前到期待复习 */
    public record AnalyticsProblemsVO(
            Long solved,
            Long dueReview) {
    }

    /** 求职：applied=区间新增投递，byStage=当前各阶段计数 */
    public record AnalyticsJobsVO(
            Long applied,
            List<AnalyticsStageVO> byStage) {
    }

    /** 求职单阶段计数 */
    public record AnalyticsStageVO(
            String stage,
            Long count) {
    }


    /**
     * 习惯看板条目（GET /api/habits 返回项，POST /api/habits 创建结果同结构）
     *
     * @param id           习惯 ID
     * @param name         习惯名称
     * @param color        颜色标识：gray/red/orange/amber/green/teal/blue/purple
     * @param checkedToday 今天（Asia/Shanghai）是否已完成
     * @param streak       当前连击（skip 不断连击；今天无记录则从昨天起数）
     * @param monthCount   本月完成次数（不含 skip）
     * @param heatmap      近 84 天（12 周）逐日记录，从 84 天前到今天按日期升序，前端按周排列
     */
    public record HabitVO(
            Long id,
            String name,
            String color,
            Boolean checkedToday,
            Integer streak,
            Long monthCount,
            List<HabitDayVO> heatmap) {
    }

    /**
     * 习惯逐日记录项（看板热力图与强度折线通用）
     *
     * @param date      自然日 yyyy-MM-dd
     * @param status    done=完成，skip=跳过（生病等，不断连击），无记录时为 null
     * @param intensity 完成强度 1-5，可空
     */
    public record HabitDayVO(
            String date,
            String status,
            Integer intensity) {
    }

    /**
     * 打卡/取消结果（checkin / uncheck 均返回该日期最新状态）
     *
     * @param date      日期 yyyy-MM-dd
     * @param status    done/skip，取消后为 null
     * @param intensity 完成强度，可空
     */
    public record HabitCheckinResp(
            String date,
            String status,
            Integer intensity) {
    }

    /**
     * 单个习惯的统计四件套（GET /api/habits/{id}/stats）
     *
     * @param streak         当前连击
     * @param bestStreak     历史最长连击
     * @param totalDone      累计完成天数
     * @param totalSkip      累计跳过天数
     * @param intensityTrend 近 84 天逐日记录（强度折线用）
     * @param weekdayFreq    周一至周日的完成/跳过频率
     * @param month          当前返回的月历月份 yyyy-MM
     * @param monthMatrix    月历矩阵：6 周 × 7 天，周一为首列，非本月格子 inMonth=false
     */
    public record HabitStatsVO(
            Integer streak,
            Integer bestStreak,
            Long totalDone,
            Long totalSkip,
            List<HabitDayVO> intensityTrend,
            List<HabitWeekdayVO> weekdayFreq,
            String month,
            List<HabitWeekVO> monthMatrix) {
    }

    /**
     * 周几频率项
     *
     * @param weekday 周几：1=周一 … 7=周日
     * @param done    该周几累计完成次数
     * @param skip    该周几累计跳过次数
     * @param elapsed 习惯创建以来该周几经过的天数
     * @param rate    完成率 done/elapsed
     */
    public record HabitWeekdayVO(
            Integer weekday,
            Long done,
            Long skip,
            Long elapsed,
            Double rate) {
    }

    /** 月历矩阵的一行（一周 7 天，周一起） */
    public record HabitWeekVO(
            List<HabitMatrixCellVO> days) {
    }

    /**
     * 月历单元格
     *
     * @param date      日期 yyyy-MM-dd
     * @param inMonth   是否属于当前查看月份
     * @param status    done/skip，无记录为 null
     * @param intensity 完成强度，可空
     */
    public record HabitMatrixCellVO(
            String date,
            Boolean inMonth,
            String status,
            Integer intensity) {
    }

    /**
     * 刷题记录条目（GET /api/problems 返回项，POST/PUT /api/problems 返回同结构）
     *
     * @param id           题目 ID
     * @param title        题目标题
     * @param platform     题目平台（力扣/牛客等自由文本），可空
     * @param url          题目链接，可空
     * @param difficulty   难度：easy/medium/hard，可空
     * @param tags         标签（逗号分隔），可空
     * @param note         一句话复盘笔记，可空
     * @param solvedAt     刷题日期 yyyy-MM-dd
     * @param reviewCount  已复盘（重刷）次数
     * @param nextReviewAt 下次重刷日期 yyyy-MM-dd，可空=不进重刷队列
     */
    public record ProblemVO(
            Long id,
            String title,
            String platform,
            String url,
            String difficulty,
            String tags,
            String note,
            String solvedAt,
            Integer reviewCount,
            String nextReviewAt) {
    }

    /**
     * 刷题统计行（GET /api/problems/stats）
     *
     * @param total     累计题数（未删除）
     * @param weekCount 本周新刷题数（solved_at 落在本周一..今天，Asia/Shanghai 周一锚点）
     * @param dueCount  待重刷数（next_review_at 非空且 ≤ 今天，与重刷队列同口径）
     */
    public record ProblemStatsVO(
            Long total,
            Long weekCount,
            Long dueCount) {
    }

    /**
     * 复盘一次结果（POST /api/problems/{id}/review）
     *
     * @param nextReviewAt 本次复盘后的下次重刷日期 yyyy-MM-dd
     */
    public record ProblemReviewResp(
            String nextReviewAt) {
    }

    /**
     * 求职投递记录条目（GET /api/jobs 返回项，POST/PUT /api/jobs 返回同结构）
     *
     * @param id        投递记录 ID
     * @param company   公司名称
     * @param position  岗位名称，可空
     * @param stage     当前阶段：applied=投递中 written=笔试 first=一面 second=二面 third=三面 hr=HR面 offer=Offer closed=已结束
     * @param appliedAt 投递日期 yyyy-MM-dd，可空
     * @param note      备注（最近进展/面经要点），可空
     * @param updatedAt 最后更新时间，看板卡片排序依据（最近动的排前面）
     */
    public record JobVO(
            Long id,
            String company,
            String position,
            String stage,
            String appliedAt,
            String note,
            LocalDateTime updatedAt) {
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
     * 转盘列表项（GET /api/wheels 返回项）
     *
     * @param id            转盘 ID
     * @param name          转盘名称
     * @param itemCount     参与任务数（只计未删除任务）
     * @param lastSpinAt    最近一次抽取时间，从未抽过为 null
     * @param lastSpinTitle 最近一次抽中的任务标题快照，从未抽过为 null
     */
    public record WheelVO(
            Long id,
            String name,
            Integer itemCount,
            LocalDateTime lastSpinAt,
            String lastSpinTitle) {
    }

    /**
     * 转盘条目（GET /api/wheels/{id} / PUT /api/wheels/{id}/items 返回项；任务已删除的条目不出现在结果中）
     *
     * @param id     条目 ID
     * @param taskId 任务 ID
     * @param title  任务当前标题
     */
    public record WheelItemVO(
            Long id,
            Long taskId,
            String title) {
    }

    /**
     * 转盘抽取记录（GET /api/wheels/{id} 返回项，POST /api/wheels/{id}/spin 响应）
     *
     * @param id          记录 ID
     * @param wheelId     转盘 ID
     * @param taskId      抽中任务 ID
     * @param taskTitle   抽中任务标题快照
     * @param itemCount   抽取时参与任务数
     * @param items       抽取时参与任务标题快照
     * @param createdAt   抽取时间
     */
    public record WheelSpinRecordVO(
            Long id,
            Long wheelId,
            Long taskId,
            String taskTitle,
            Integer itemCount,
            List<String> items,
            LocalDateTime createdAt) {
    }

    /**
     * 转盘详情（GET /api/wheels/{id}）
     *
     * @param id      转盘 ID
     * @param name    转盘名称
     * @param items   参与任务条目（按条目顺序）
     * @param records 最近 50 条抽取记录，时间倒序
     */
    public record WheelDetailVO(
            Long id,
            String name,
            List<WheelItemVO> items,
            List<WheelSpinRecordVO> records) {
    }
}
