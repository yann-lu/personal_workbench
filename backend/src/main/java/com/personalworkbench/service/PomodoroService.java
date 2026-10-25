package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.PomodoroSession;
import com.personalworkbench.entity.Task;
import com.personalworkbench.mapper.PomodoroSessionMapper;
import com.personalworkbench.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 番茄钟会话生命周期：服务端计时口径，started_at 为计时的真源。
 */
@Service
@RequiredArgsConstructor
public class PomodoroService {

    /** 计时模式：正计时 */
    private static final int MODE_COUNT_UP = 1;
    /** 计时模式：倒计时 */
    private static final int MODE_COUNT_DOWN = 2;
    /** 计时模式：手动补录（不经计时器，直接落一条已完成会话） */
    private static final int MODE_MANUAL = 3;
    /** 会话状态：进行中 */
    private static final int STATUS_RUNNING = 1;
    /** 会话状态：完成 */
    private static final int STATUS_FINISHED = 2;
    /** 会话状态：中断 */
    private static final int STATUS_INTERRUPTED = 3;
    /** 倒计时目标时长上限：24 小时（秒） */
    private static final long MAX_PLANNED_SECONDS = 24 * 3600L;
    /** 手动补录时长上限：24 小时（分钟） */
    private static final int MAX_MANUAL_MINUTES = 24 * 60;
    /** 分页大小上限 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 统计：taskTop 返回条数上限 */
    private static final int TASK_TOP_LIMIT = 10;
    /** 统计时间范围：今日 */
    private static final String RANGE_TODAY = "today";
    /** 统计时间范围：本周（周一起） */
    private static final String RANGE_WEEK = "week";
    /** 统计时间范围：本月（1 日起） */
    private static final String RANGE_MONTH = "month";
    /** 统计时间范围：近 30 天（滚动窗口） */
    private static final String RANGE_LAST30 = "last30";
    /** 统计时间范围：近 90 天（滚动窗口） */
    private static final String RANGE_LAST90 = "last90";
    /** 统计时间范围：全部 */
    private static final String RANGE_ALL = "all";
    /** 合法统计范围集合（未知值回退 week） */
    private static final Set<String> STAT_RANGES = Set.of(RANGE_TODAY, RANGE_WEEK, RANGE_MONTH,
            RANGE_LAST30, RANGE_LAST90, RANGE_ALL);
    /** 统计时区：今日/本周归属与 JacksonConfig 序列化口径一致（Asia/Shanghai） */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final PomodoroSessionMapper pomodoroSessionMapper;
    private final TaskMapper taskMapper;

    @Transactional
    public Responses.PomodoroSessionResp start(Long userId, Requests.PomodoroStartRequest request) {
        Integer mode = request.mode();
        if (mode == null || (mode != MODE_COUNT_UP && mode != MODE_COUNT_DOWN)) {
            throw BizException.badRequest("mode 仅支持 1=正计时 或 2=倒计时");
        }
        Long plannedSeconds = request.plannedSeconds();
        if (mode == MODE_COUNT_DOWN) {
            if (plannedSeconds == null || plannedSeconds <= 0) {
                throw BizException.badRequest("倒计时模式必须提供 plannedSeconds 且大于 0");
            }
            if (plannedSeconds > MAX_PLANNED_SECONDS) {
                throw BizException.badRequest("plannedSeconds 不能超过 24 小时");
            }
        }
        if (findRunning(userId) != null) {
            throw BizException.conflict("已有进行中的专注");
        }
        if (request.taskId() != null) {
            // task/project 表均无 user_id 列（单用户数据模型），
            // "属于该用户"只能退化为存在性校验；@TableLogic 会自动过滤已删除任务
            Task task = taskMapper.selectById(request.taskId());
            if (task == null) {
                throw BizException.notFound("任务不存在");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        PomodoroSession session = new PomodoroSession();
        session.setUserId(userId);
        session.setTaskId(request.taskId());
        session.setMode(mode);
        session.setPlannedSeconds(mode == MODE_COUNT_DOWN ? plannedSeconds : null);
        session.setStartedAt(now);
        session.setPausedAt(null);
        session.setPausedSeconds(0L);
        session.setEndedAt(null);
        session.setActualSeconds(null);
        session.setStatus(STATUS_RUNNING);
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session.setDeleted(0);
        pomodoroSessionMapper.insert(session);
        return toResp(session);
    }

    public Responses.PomodoroSessionResp getActive(Long userId) {
        PomodoroSession session = findRunning(userId);
        return session == null ? null : toResp(session);
    }

    /**
     * 手动补录一条已完成会话（不经计时器）：mode=3、status=2，started_at 由用户指定且不能晚于当前时间，
     * actual_seconds = durationMinutes × 60，ended_at = started_at + 时长。
     * 补录记录与计时产生的记录同口径进统计/榜单/任务明细。
     */
    @Transactional
    public Responses.PomodoroSessionResp createManual(Long userId, Requests.PomodoroManualCreateRequest request) {
        Integer durationMinutes = request.durationMinutes();
        if (durationMinutes == null || durationMinutes < 1 || durationMinutes > MAX_MANUAL_MINUTES) {
            throw BizException.badRequest("durationMinutes 仅支持 1-1440 分钟");
        }
        if (request.taskId() != null) {
            // 与 start 一致的存在性校验：@TableLogic 自动过滤已删除任务
            Task task = taskMapper.selectById(request.taskId());
            if (task == null) {
                throw BizException.notFound("任务不存在");
            }
        }
        LocalDateTime startedAt = parseStartedAt(request.startedAt());
        if (startedAt.isAfter(LocalDateTime.now())) {
            throw BizException.badRequest("开始时间不能晚于当前时间");
        }
        LocalDateTime now = LocalDateTime.now();
        PomodoroSession session = new PomodoroSession();
        session.setUserId(userId);
        session.setTaskId(request.taskId());
        session.setMode(MODE_MANUAL);
        session.setPlannedSeconds(null);
        session.setStartedAt(startedAt);
        session.setPausedAt(null);
        session.setPausedSeconds(0L);
        session.setEndedAt(startedAt.plusMinutes(durationMinutes));
        session.setActualSeconds(durationMinutes * 60L);
        session.setStatus(STATUS_FINISHED);
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session.setDeleted(0);
        pomodoroSessionMapper.insert(session);
        return toResp(session);
    }

    @Transactional
    public Responses.PomodoroSessionResp pause(Long userId, Long id) {
        PomodoroSession session = getOwnedRunning(userId, id);
        if (session.getPausedAt() != null) {
            throw BizException.notFound("会话不存在或状态不允许");
        }
        LocalDateTime now = LocalDateTime.now();
        session.setPausedAt(now);
        session.setUpdatedAt(now);
        pomodoroSessionMapper.updateById(session);
        return toResp(session);
    }

    @Transactional
    public Responses.PomodoroSessionResp resume(Long userId, Long id) {
        PomodoroSession session = getOwnedRunning(userId, id);
        if (session.getPausedAt() == null) {
            throw BizException.notFound("会话不存在或状态不允许");
        }
        LocalDateTime now = LocalDateTime.now();
        long pausedSegment = Math.max(0, Duration.between(session.getPausedAt(), now).getSeconds());
        long pausedTotal = (session.getPausedSeconds() == null ? 0 : session.getPausedSeconds()) + pausedSegment;
        // paused_at 要显式置回 NULL，而 updateById 默认跳过 null 字段，所以这里用 UpdateWrapper
        UpdateWrapper<PomodoroSession> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", session.getId())
                .set("paused_at", null)
                .set("paused_seconds", pausedTotal)
                .set("updated_at", now);
        pomodoroSessionMapper.update(null, wrapper);
        session.setPausedAt(null);
        session.setPausedSeconds(pausedTotal);
        session.setUpdatedAt(now);
        return toResp(session);
    }

    @Transactional
    public Responses.PomodoroSessionResp finish(Long userId, Long id, Integer status) {
        if (status == null || (status != STATUS_FINISHED && status != STATUS_INTERRUPTED)) {
            throw BizException.badRequest("status 仅支持 2=完成 或 3=中断");
        }
        PomodoroSession session = getOwnedRunning(userId, id);
        LocalDateTime now = LocalDateTime.now();
        // 暂停中结束时，把当前这段暂停也计入暂停累计
        long pausedTotal = (session.getPausedSeconds() == null ? 0 : session.getPausedSeconds())
                + (session.getPausedAt() != null
                        ? Math.max(0, Duration.between(session.getPausedAt(), now).getSeconds())
                        : 0);
        long actualSeconds = Math.max(0, Duration.between(session.getStartedAt(), now).getSeconds() - pausedTotal);
        session.setEndedAt(now);
        session.setActualSeconds(actualSeconds);
        session.setStatus(status);
        session.setUpdatedAt(now);
        pomodoroSessionMapper.updateById(session);
        return toResp(session);
    }

    public Responses.PomodoroSessionPageResp page(Long userId, int page, int size,
                                                  Integer mode, Integer status,
                                                  LocalDate from, LocalDate to) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Page<PomodoroSession> pageParam = new Page<>(safePage, safeSize);
        QueryWrapper<PomodoroSession> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId);
        if (mode != null) {
            if (mode != MODE_COUNT_UP && mode != MODE_COUNT_DOWN && mode != MODE_MANUAL) {
                throw BizException.badRequest("mode 仅支持 1=正计时 / 2=倒计时 / 3=补录");
            }
            wrapper.eq("mode", mode);
        }
        if (status != null) {
            if (status != STATUS_RUNNING && status != STATUS_FINISHED && status != STATUS_INTERRUPTED) {
                throw BizException.badRequest("status 仅支持 1=进行中 / 2=完成 / 3=中断");
            }
            wrapper.eq("status", status);
        }
        // 日期窗口按 started_at 的自然日（Asia/Shanghai）归属，from/to 均含边界
        if (from != null) {
            wrapper.ge("started_at", from.atStartOfDay());
        }
        if (to != null) {
            wrapper.lt("started_at", to.plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc("started_at", "id");
        pomodoroSessionMapper.selectPage(pageParam, wrapper);
        List<Responses.PomodoroSessionResp> records = pageParam.getRecords().stream()
                .map(this::toResp)
                .toList();
        return new Responses.PomodoroSessionPageResp(records, pageParam.getTotal(), safePage, safeSize);
    }

    /**
     * 统计页聚合：支持时间范围（today/week/month/last30/last90/all）。
     * 口径：时长类指标只计当前用户、未删除（@TableLogic 自动过滤）、status=2 完成的会话，时长取 actual_seconds；
     * 时间归属以 started_at 的自然日/小时（Asia/Shanghai）为准；中断会话只计入 interruptedCount。
     * 单人数据量小，全历史一次查（完成+中断）后内存聚合，顺带算出与 range 无关的今日/全历史/连续天数指标。
     */
    public Responses.PomodoroStatsResp stats(Long userId, String range) {
        String safeRange = STAT_RANGES.contains(range) ? range : RANGE_WEEK;
        LocalDate today = LocalDate.now(ZONE);
        // 范围起点（含）；all 为 null 表示不限下界
        LocalDate rangeStart = switch (safeRange) {
            case RANGE_TODAY -> today;
            case RANGE_WEEK -> today.with(DayOfWeek.MONDAY);
            case RANGE_MONTH -> today.withDayOfMonth(1);
            case RANGE_LAST30 -> today.minusDays(29);
            case RANGE_LAST90 -> today.minusDays(89);
            default -> null;
        };

        // deleted=0 由 @TableLogic 自动追加；完成+中断都查（中断只出次数）
        List<PomodoroSession> sessions = pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .eq("user_id", userId)
                .in("status", STATUS_FINISHED, STATUS_INTERRUPTED));

        // task→project 映射：项目维度聚合用；任务被删后映射缺失，其时长只留在任务/总口径
        Map<Long, Long> taskProject = taskMapper.selectList(new QueryWrapper<Task>()
                        .select("id", "project_id"))
                .stream()
                .filter(task -> task.getProjectId() != null)
                .collect(Collectors.toMap(Task::getId, Task::getProjectId, (a, b) -> a));

        Totals todayTotals = new Totals();
        Totals rangeTotals = new Totals();
        Totals allTimeTotals = new Totals();
        long interruptedCount = 0;
        long maxSessionSeconds = 0;
        Map<LocalDate, Totals> dailyTotals = new HashMap<>();
        Map<Integer, Totals> hourTotals = new HashMap<>();
        Map<Integer, Totals> weekdayTotals = new HashMap<>();
        Map<Long, Totals> taskTotals = new HashMap<>();
        Map<Long, Totals> projectTotals = new HashMap<>();
        // 全历史完成会话的自然日集合：连续天数（streak）用
        Set<LocalDate> finishedDates = new HashSet<>();

        for (PomodoroSession session : sessions) {
            if (session.getStartedAt() == null) {
                continue;
            }
            LocalDateTime startedAt = session.getStartedAt();
            LocalDate date = startedAt.toLocalDate();
            if (session.getStatus() != null && session.getStatus() == STATUS_INTERRUPTED) {
                if (inRange(date, rangeStart, today)) {
                    interruptedCount++;
                }
                continue;
            }
            // 以下均为完成会话
            allTimeTotals.add(session.getActualSeconds());
            finishedDates.add(date);
            if (date.equals(today)) {
                todayTotals.add(session.getActualSeconds());
            }
            if (!inRange(date, rangeStart, today)) {
                continue;
            }
            rangeTotals.add(session.getActualSeconds());
            maxSessionSeconds = Math.max(maxSessionSeconds, session.getActualSeconds() == null ? 0L : session.getActualSeconds());
            dailyTotals.computeIfAbsent(date, key -> new Totals()).add(session.getActualSeconds());
            hourTotals.computeIfAbsent(startedAt.getHour(), key -> new Totals()).add(session.getActualSeconds());
            weekdayTotals.computeIfAbsent(startedAt.getDayOfWeek().getValue(), key -> new Totals())
                    .add(session.getActualSeconds());
            if (session.getTaskId() != null) {
                taskTotals.computeIfAbsent(session.getTaskId(), key -> new Totals()).add(session.getActualSeconds());
                Long projectId = taskProject.get(session.getTaskId());
                if (projectId != null) {
                    projectTotals.computeIfAbsent(projectId, key -> new Totals()).add(session.getActualSeconds());
                }
            }
        }

        return new Responses.PomodoroStatsResp(
                safeRange,
                buildRangeStart(finishedDates, rangeStart),
                todayTotals.seconds,
                todayTotals.count,
                rangeTotals.seconds,
                rangeTotals.count,
                (long) dailyTotals.size(),
                interruptedCount,
                rangeTotals.count == 0 ? 0L : rangeTotals.seconds / rangeTotals.count,
                maxSessionSeconds,
                currentStreak(finishedDates, today),
                longestStreak(finishedDates),
                allTimeTotals.seconds,
                allTimeTotals.count,
                buildDaily(dailyTotals, rangeStart, today, finishedDates),
                buildHourDist(hourTotals),
                buildWeekdayDist(weekdayTotals),
                buildProjectStats(projectTotals),
                buildTaskTop(taskTotals));
    }

    private boolean inRange(LocalDate date, LocalDate rangeStart, LocalDate today) {
        return (rangeStart == null || !date.isBefore(rangeStart)) && !date.isAfter(today);
    }

    /** all 档的起点取最早记录日期，其余档回显传入起点；无任何记录时为 null */
    private String buildRangeStart(Set<LocalDate> finishedDates, LocalDate rangeStart) {
        if (rangeStart != null) {
            return rangeStart.toString();
        }
        return finishedDates.stream().min(Comparator.naturalOrder()).map(LocalDate::toString).orElse(null);
    }

    /** 范围内逐日明细：固定档从起点补零到今天；all 档从最早记录日到今天（无记录返回空列表） */
    private List<Responses.DailyItem> buildDaily(Map<LocalDate, Totals> dailyTotals,
                                                 LocalDate rangeStart, LocalDate today,
                                                 Set<LocalDate> finishedDates) {
        LocalDate start = rangeStart != null
                ? rangeStart
                : finishedDates.stream().min(Comparator.naturalOrder()).orElse(null);
        if (start == null || start.isAfter(today)) {
            return List.of();
        }
        List<Responses.DailyItem> daily = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(today); date = date.plusDays(1)) {
            Totals totals = dailyTotals.get(date);
            daily.add(new Responses.DailyItem(date.toString(),
                    totals == null ? 0L : totals.seconds,
                    totals == null ? 0L : totals.count));
        }
        return daily;
    }

    /** 0-23 时固定 24 条，无数据补零 */
    private List<Responses.HourItem> buildHourDist(Map<Integer, Totals> hourTotals) {
        List<Responses.HourItem> hourDist = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            Totals totals = hourTotals.get(hour);
            hourDist.add(new Responses.HourItem(hour,
                    totals == null ? 0L : totals.seconds,
                    totals == null ? 0L : totals.count));
        }
        return hourDist;
    }

    /** 周一至周日固定 7 条（DayOfWeek 1-7），无数据补零 */
    private List<Responses.WeekdayItem> buildWeekdayDist(Map<Integer, Totals> weekdayTotals) {
        List<Responses.WeekdayItem> weekdayDist = new ArrayList<>(7);
        for (int weekday = 1; weekday <= 7; weekday++) {
            Totals totals = weekdayTotals.get(weekday);
            weekdayDist.add(new Responses.WeekdayItem(weekday,
                    totals == null ? 0L : totals.seconds,
                    totals == null ? 0L : totals.count));
        }
        return weekdayDist;
    }

    /** 项目维度聚合：按秒数降序、秒数相同按项目 ID 升序 */
    private List<Responses.ProjectStatItem> buildProjectStats(Map<Long, Totals> projectTotals) {
        return projectTotals.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<Long, Totals> entry) -> entry.getValue().seconds)
                        .reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new Responses.ProjectStatItem(entry.getKey(),
                        entry.getValue().seconds,
                        entry.getValue().count))
                .toList();
    }

    /** 任务 Top10：按秒数降序，秒数相同按任务 ID 升序保证顺序稳定 */
    private List<Responses.TaskTopItem> buildTaskTop(Map<Long, Totals> taskTotals) {
        return taskTotals.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<Long, Totals> entry) -> entry.getValue().seconds)
                        .reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(TASK_TOP_LIMIT)
                .map(entry -> new Responses.TaskTopItem(entry.getKey(),
                        entry.getValue().seconds,
                        entry.getValue().count))
                .toList();
    }

    /**
     * 当前连续专注天数：从今天往回数；今天还没专注不打断连续，从昨天起算。
     */
    private long currentStreak(Set<LocalDate> finishedDates, LocalDate today) {
        LocalDate cursor = finishedDates.contains(today) ? today : today.minusDays(1);
        long streak = 0;
        while (finishedDates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    /** 历史最长连续专注天数：排序后扫描连续段 */
    private long longestStreak(Set<LocalDate> finishedDates) {
        long longest = 0;
        long streak = 0;
        LocalDate prev = null;
        List<LocalDate> sorted = finishedDates.stream().sorted().toList();
        for (LocalDate date : sorted) {
            streak = prev != null && prev.plusDays(1).equals(date) ? streak + 1 : 1;
            longest = Math.max(longest, streak);
            prev = date;
        }
        return longest;
    }

    /**
     * 项目维度专注聚合：该项目下每个任务的完成会话秒数/次数合计（全历史，无时间窗口）。
     * 口径与 stats.taskTop 一致：只计 status=2 完成会话、时长取 actual_seconds；
     * deleted=0 由 @TableLogic 自动追加。项目下无任务时返回空列表；
     * 结果按秒数降序、秒数相同按任务 ID 升序（与 taskTop 排序规则一致）。
     */
    public List<Responses.FocusSummaryVO> focusSummary(Long projectId) {
        List<Long> taskIds = taskMapper.selectList(new QueryWrapper<Task>()
                        .select("id")
                        .eq("project_id", projectId))
                .stream()
                .map(Task::getId)
                .toList();
        if (taskIds.isEmpty()) {
            return List.of();
        }
        // 聚合下推到 SQL（全历史聚合无窗口上限）；列别名写成驼峰，
        // 使 selectMaps 返回的 key 在 map-underscore-to-camel-case 开/关两种配置下都稳定
        List<Map<String, Object>> rows = pomodoroSessionMapper.selectMaps(new QueryWrapper<PomodoroSession>()
                .select("task_id AS taskId", "SUM(actual_seconds) AS seconds", "COUNT(*) AS count")
                .in("task_id", taskIds)
                .eq("status", STATUS_FINISHED)
                .groupBy("task_id"));
        return rows.stream()
                .map(row -> new Responses.FocusSummaryVO(
                        ((Number) row.get("taskId")).longValue(),
                        row.get("seconds") == null ? 0L : ((Number) row.get("seconds")).longValue(),
                        ((Number) row.get("count")).longValue()))
                .sorted(Comparator.comparingLong(Responses.FocusSummaryVO::seconds).reversed()
                        .thenComparing(Responses.FocusSummaryVO::taskId))
                .toList();
    }

    /**
     * 任务维度专注明细：该任务全部完成会话（status=2）+ 合计秒数/次数，口径与 stats 一致；
     * deleted=0 由 @TableLogic 自动追加。明细复用 /page 的 Resp 组装（toResp，字段完全一致），
     * 按 started_at 倒序（同 id 兜底，与 /page 排序一致）。任务无完成会话时返回 0/0/空明细。
     */
    public Responses.TaskFocusVO byTask(Long taskId) {
        List<PomodoroSession> sessions = pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .eq("task_id", taskId)
                .eq("status", STATUS_FINISHED)
                .orderByDesc("started_at", "id"));
        List<Responses.PomodoroSessionResp> records = sessions.stream()
                .map(this::toResp)
                .toList();
        long totalSeconds = sessions.stream()
                .mapToLong(session -> session.getActualSeconds() == null ? 0L : session.getActualSeconds())
                .sum();
        return new Responses.TaskFocusVO(totalSeconds, (long) sessions.size(), records);
    }

    private PomodoroSession findRunning(Long userId) {
        return pomodoroSessionMapper.selectOne(new QueryWrapper<PomodoroSession>()
                .eq("user_id", userId)
                .eq("status", STATUS_RUNNING)
                .orderByDesc("id")
                .last("LIMIT 1"));
    }

    /** 解析补录开始时间：接受 yyyy-MM-dd HH:mm 或 ISO（yyyy-MM-ddTHH:mm[:ss]），空格分隔统一转 T */
    private LocalDateTime parseStartedAt(String text) {
        if (text == null || text.isBlank()) {
            throw BizException.badRequest("开始时间不能为空");
        }
        try {
            return LocalDateTime.parse(text.trim().replace(' ', 'T'));
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("开始时间格式必须为 yyyy-MM-dd HH:mm");
        }
    }

    private PomodoroSession getOwnedRunning(Long userId, Long id) {
        PomodoroSession session = pomodoroSessionMapper.selectById(id);
        if (session == null || !userId.equals(session.getUserId())
                || session.getStatus() == null || session.getStatus() != STATUS_RUNNING) {
            throw BizException.notFound("会话不存在或状态不允许");
        }
        return session;
    }

    /**
     * 净专注秒数 = now - started_at - 暂停累计（含当前未结算的暂停段）；暂停中结果恒定，即自然冻结。
     */
    private long elapsedSeconds(PomodoroSession session, LocalDateTime now) {
        long pausedTotal = session.getPausedSeconds() == null ? 0 : session.getPausedSeconds();
        if (session.getPausedAt() != null) {
            pausedTotal += Duration.between(session.getPausedAt(), now).getSeconds();
        }
        return Math.max(0, Duration.between(session.getStartedAt(), now).getSeconds() - pausedTotal);
    }

    private Responses.PomodoroSessionResp toResp(PomodoroSession session) {
        boolean running = session.getStatus() != null && session.getStatus() == STATUS_RUNNING;
        Long elapsedSeconds = running ? elapsedSeconds(session, LocalDateTime.now()) : session.getActualSeconds();
        return new Responses.PomodoroSessionResp(
                session.getId(),
                session.getTaskId(),
                session.getMode(),
                session.getPlannedSeconds(),
                session.getStartedAt(),
                session.getPausedAt(),
                session.getPausedSeconds(),
                session.getEndedAt(),
                session.getActualSeconds(),
                session.getStatus(),
                elapsedSeconds,
                System.currentTimeMillis());
    }

    /**
     * 统计累加器：净专注秒数 + 完成会话次数（带字段对象，避免 long[] 下标数组区分含义）
     */
    private static final class Totals {

        /** 净专注秒数合计 */
        private long seconds;

        /** 完成会话次数合计 */
        private long count;

        private void add(Long actualSeconds) {
            this.seconds += actualSeconds == null ? 0L : actualSeconds;
            this.count++;
        }
    }
}
