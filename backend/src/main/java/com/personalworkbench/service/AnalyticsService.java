package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Habit;
import com.personalworkbench.entity.HabitCheckin;
import com.personalworkbench.entity.JobApplication;
import com.personalworkbench.entity.PomodoroSession;
import com.personalworkbench.entity.Problem;
import com.personalworkbench.entity.Project;
import com.personalworkbench.entity.Task;
import com.personalworkbench.mapper.HabitCheckinMapper;
import com.personalworkbench.mapper.HabitMapper;
import com.personalworkbench.mapper.JobApplicationMapper;
import com.personalworkbench.mapper.PomodoroSessionMapper;
import com.personalworkbench.mapper.ProblemMapper;
import com.personalworkbench.mapper.ProjectMapper;
import com.personalworkbench.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 复盘分析聚合：周/月/季/年区间的任务与专注统计，并纳入习惯/刷题/求职数据。
 *
 * <p>口径与 {@link JournalService} 一致（Asia/Shanghai）：
 * <ul>
 *   <li>完成任务 = task.done_at 落在区间 [start 0点, end 0点)</li>
 *   <li>专注 = pomodoro_session.started_at 落在同区间且 status=2，时长取 actual_seconds</li>
 *   <li>刷题按 solved_at（yyyy-MM-dd 字符串字典序比较），求职按 applied_at，习惯按 checkin_date</li>
 * </ul>
 * 单人本地数据量小，统计窗口内一次查全、内存聚合，思路与 PomodoroService.stats 一致。
 */
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private static final int POMODORO_STATUS_FINISHED = 2;
    /** 年热力图窗口天数（含结束日当天向前共 365 天） */
    private static final int YEAR_WINDOW_DAYS = 365;
    /** 求职阶段固定顺序（与前端看板列一致） */
    private static final List<String> JOB_STAGES = List.of(
            "applied", "written", "first", "second", "third", "hr", "offer", "closed");

    private final TaskMapper taskMapper;
    private final PomodoroSessionMapper pomodoroSessionMapper;
    private final ProjectMapper projectMapper;
    private final HabitMapper habitMapper;
    private final HabitCheckinMapper habitCheckinMapper;
    private final ProblemMapper problemMapper;
    private final JobApplicationMapper jobApplicationMapper;

    /**
     * 聚合指定区间的复盘数据。
     *
     * @param range  区间类型：week/month/quarter/year
     * @param anchor 锚点日期 yyyy-MM-dd（区间取锚点所在自然周/月/季/年），可空=今天
     */
    public Responses.AnalyticsVO analytics(String range, String anchor) {
        if (range == null || range.isBlank()) {
            throw BizException.badRequest("range 不能为空");
        }
        LocalDate anchorDate = anchor == null || anchor.isBlank()
                ? LocalDate.now(FieldValueCodec.ZONE) : parseDate(anchor);
        Window window = switch (range.trim()) {
            case "week" -> {
                LocalDate start = anchorDate.with(DayOfWeek.MONDAY);
                yield new Window(start, start.plusDays(7));
            }
            case "month" -> {
                LocalDate start = anchorDate.withDayOfMonth(1);
                yield new Window(start, start.plusMonths(1));
            }
            case "quarter" -> {
                int firstMonth = (anchorDate.getMonthValue() - 1) / 3 * 3 + 1;
                LocalDate start = LocalDate.of(anchorDate.getYear(), firstMonth, 1);
                yield new Window(start, start.plusMonths(3));
            }
            case "year" -> {
                LocalDate start = LocalDate.of(anchorDate.getYear(), 1, 1);
                yield new Window(start, start.plusYears(1));
            }
            default -> throw BizException.badRequest("range 仅支持 week/month/quarter/year");
        };

        Aggregation current = aggregate(window);
        long days = java.time.temporal.ChronoUnit.DAYS.between(window.start(), window.endExclusive());
        Aggregation previous = aggregate(new Window(
                window.start().minusDays(days), window.start()));

        Responses.AnalyticsBestDayVO bestDay = current.bestFocusDate() == null
                ? null
                : new Responses.AnalyticsBestDayVO(current.bestFocusDate().toString(),
                        current.focusByDay().getOrDefault(current.bestFocusDate(), 0L));

        Responses.AnalyticsKpi kpi = new Responses.AnalyticsKpi(
                current.completedTasks(),
                current.focusSeconds(),
                current.pomodoroCount(),
                current.activeDays(),
                current.focusSeconds() / Math.max(1, days),
                bestDay,
                new Responses.AnalyticsPrevVO(previous.completedTasks(), previous.focusSeconds(),
                        previous.pomodoroCount(), previous.activeDays()));

        return new Responses.AnalyticsVO(range.trim(), window.start().toString(),
                window.endExclusive().toString(), kpi,
                buildDaySeries(window, current),
                buildYearDays(window.endExclusive()),
                buildWeekdayHour(window.endExclusive()),
                buildProjects(window, current),
                buildHabits(window),
                buildProblems(window),
                buildJobs(window));
    }

    // ---- 区间核心聚合 ----

    /** 查询窗口内完成任务与完成番茄会话，产出核心指标与逐日分布 */
    private Aggregation aggregate(Window window) {
        LocalDateTime startAt = window.start().atStartOfDay();
        LocalDateTime endAt = window.endExclusive().atStartOfDay();

        Map<LocalDate, Long> completedByDay = new HashMap<>();
        long completedTasks = 0;
        for (Task task : taskMapper.selectList(new QueryWrapper<Task>()
                .ge("done_at", startAt)
                .lt("done_at", endAt))) {
            completedTasks++;
            if (task.getDoneAt() != null) {
                completedByDay.merge(task.getDoneAt().toLocalDate(), 1L, Long::sum);
            }
        }

        Map<LocalDate, Long> focusByDay = new HashMap<>();
        Map<LocalDate, Long> pomodoroByDay = new HashMap<>();
        long focusSeconds = 0;
        long pomodoroCount = 0;
        for (PomodoroSession session : pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .ge("started_at", startAt)
                .lt("started_at", endAt)
                .eq("status", POMODORO_STATUS_FINISHED))) {
            long seconds = session.getActualSeconds() == null ? 0L : session.getActualSeconds();
            focusSeconds += seconds;
            pomodoroCount++;
            if (session.getStartedAt() != null) {
                LocalDate day = session.getStartedAt().toLocalDate();
                focusByDay.merge(day, seconds, Long::sum);
                pomodoroByDay.merge(day, 1L, Long::sum);
            }
        }

        long activeDays = 0;
        LocalDate cursor = window.start();
        LocalDate bestDate = null;
        long bestSeconds = -1;
        while (cursor.isBefore(window.endExclusive())) {
            long dayFocus = focusByDay.getOrDefault(cursor, 0L);
            long dayCompleted = completedByDay.getOrDefault(cursor, 0L);
            if (dayFocus > 0 || dayCompleted > 0) {
                activeDays++;
            }
            if (dayFocus > bestSeconds) {
                bestSeconds = dayFocus;
                bestDate = dayFocus > 0 ? cursor : bestDate;
            }
            cursor = cursor.plusDays(1);
        }

        return new Aggregation(completedTasks, focusSeconds, pomodoroCount, activeDays,
                completedByDay, focusByDay, pomodoroByDay, bestDate);
    }

    /** 区间逐日序列（无数据补零），顺序升序 */
    private List<Responses.JournalDayVO> buildDaySeries(Window window, Aggregation agg) {
        List<Responses.JournalDayVO> days = new ArrayList<>();
        LocalDate cursor = window.start();
        while (cursor.isBefore(window.endExclusive())) {
            days.add(new Responses.JournalDayVO(cursor.toString(),
                    agg.focusByDay().getOrDefault(cursor, 0L),
                    agg.pomodoroByDay().getOrDefault(cursor, 0L),
                    agg.completedByDay().getOrDefault(cursor, 0L)));
            cursor = cursor.plusDays(1);
        }
        return days;
    }

    // ---- 年热力图 / 时段热力图 ----

    /** 以区间结束日为终点向前 365 天，返回有完成任务或专注的日期 */
    private List<Responses.AnalyticsDayVO> buildYearDays(LocalDate endExclusive) {
        LocalDate start = endExclusive.minusDays(YEAR_WINDOW_DAYS);
        Aggregation agg = aggregate(new Window(start, endExclusive));
        List<Responses.AnalyticsDayVO> days = new ArrayList<>();
        LocalDate cursor = start;
        while (cursor.isBefore(endExclusive)) {
            long completed = agg.completedByDay().getOrDefault(cursor, 0L);
            long focus = agg.focusByDay().getOrDefault(cursor, 0L);
            if (completed > 0 || focus > 0) {
                days.add(new Responses.AnalyticsDayVO(cursor.toString(), completed, focus));
            }
            cursor = cursor.plusDays(1);
        }
        return days;
    }

    /** 同 365 天窗口，番茄会话按 (星期, 小时) 计数，weekday 1=周一 … 7=周日 */
    private List<Responses.AnalyticsCellVO> buildWeekdayHour(LocalDate endExclusive) {
        LocalDate start = endExclusive.minusDays(YEAR_WINDOW_DAYS);
        Map<Integer, Long> cells = new HashMap<>();
        for (PomodoroSession session : pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .ge("started_at", start.atStartOfDay())
                .lt("started_at", endExclusive.atStartOfDay())
                .eq("status", POMODORO_STATUS_FINISHED))) {
            if (session.getStartedAt() == null) {
                continue;
            }
            LocalDateTime t = session.getStartedAt();
            int weekday = t.getDayOfWeek().getValue();
            int key = weekday * 100 + t.getHour();
            cells.merge(key, 1L, Long::sum);
        }
        return cells.entrySet().stream()
                .map(e -> new Responses.AnalyticsCellVO(e.getKey() / 100, e.getKey() % 100,
                        e.getValue()))
                .sorted(Comparator.comparingInt(Responses.AnalyticsCellVO::weekday)
                        .thenComparingInt(Responses.AnalyticsCellVO::hour))
                .toList();
    }

    // ---- 项目榜 ----

    /** 区间按项目聚合专注秒数与完成任务数，按专注降序、完成数降序 */
    private List<Responses.AnalyticsProjectVO> buildProjects(Window window, Aggregation agg) {
        Map<Long, Long> focusByProject = new HashMap<>();
        Map<Long, Long> taskByProject = new LinkedHashMap<>();
        for (PomodoroSession session : pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .ge("started_at", window.start().atStartOfDay())
                .lt("started_at", window.endExclusive().atStartOfDay())
                .eq("status", POMODORO_STATUS_FINISHED))) {
            if (session.getTaskId() != null) {
                focusByProject.merge(session.getTaskId(),
                        session.getActualSeconds() == null ? 0L : session.getActualSeconds(), Long::sum);
            }
        }
        // 专注按会话的 task_id 先挂任务，再映射项目
        Map<Long, Long> taskProject = new HashMap<>();
        if (!focusByProject.isEmpty()) {
            taskMapper.selectBatchIds(focusByProject.keySet()).forEach(
                    t -> taskProject.put(t.getId(), t.getProjectId()));
        }
        Map<Long, Long> projectFocus = new HashMap<>();
        for (Map.Entry<Long, Long> e : focusByProject.entrySet()) {
            Long projectId = taskProject.get(e.getKey());
            if (projectId != null) {
                projectFocus.merge(projectId, e.getValue(), Long::sum);
            }
        }
        for (Task task : taskMapper.selectList(new QueryWrapper<Task>()
                .ge("done_at", window.start().atStartOfDay())
                .lt("done_at", window.endExclusive().atStartOfDay()))) {
            taskByProject.merge(task.getProjectId(), 1L, Long::sum);
        }

        Map<Long, Project> projects = new HashMap<>();
        List<Long> ids = new ArrayList<>(projectFocus.keySet());
        ids.addAll(taskByProject.keySet());
        if (!ids.isEmpty()) {
            projectMapper.selectBatchIds(ids.stream().distinct().toList())
                    .forEach(p -> projects.put(p.getId(), p));
        }

        return ids.stream().distinct()
                .map(projectId -> {
                    Project project = projects.get(projectId);
                    return new Responses.AnalyticsProjectVO(projectId,
                            project == null ? "已删除项目" : project.getName(),
                            project == null ? null : project.getColor(),
                            projectFocus.getOrDefault(projectId, 0L),
                            taskByProject.getOrDefault(projectId, 0L));
                })
                .sorted(Comparator.comparingLong(Responses.AnalyticsProjectVO::focusSeconds).reversed()
                        .thenComparing(Comparator.comparingLong(
                                Responses.AnalyticsProjectVO::completedTasks).reversed())
                        .thenComparing(Responses.AnalyticsProjectVO::projectId))
                .limit(10)
                .toList();
    }

    // ---- 习惯 / 刷题 / 求职 ----

    /** 区间习惯打卡：每习惯打卡天数与完成率 */
    private Responses.AnalyticsHabitsVO buildHabits(Window window) {
        List<Habit> habits = habitMapper.selectList(null);
        if (habits.isEmpty()) {
            return new Responses.AnalyticsHabitsVO(0L, 0L, 0.0, List.of());
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(window.start(), window.endExclusive());
        List<HabitCheckin> checkins = habitCheckinMapper.selectList(new QueryWrapper<HabitCheckin>()
                .ge("checkin_date", window.start().toString())
                .lt("checkin_date", window.endExclusive().toString()));
        Map<Long, Long> byHabit = new HashMap<>();
        for (HabitCheckin checkin : checkins) {
            if ("done".equals(checkin.getStatus())) {
                byHabit.merge(checkin.getHabitId(), 1L, Long::sum);
            }
        }
        List<Responses.AnalyticsHabitVO> items = habits.stream()
                .map(h -> {
                    long count = byHabit.getOrDefault(h.getId(), 0L);
                    return new Responses.AnalyticsHabitVO(h.getId(), h.getName(), h.getColor(),
                            count, days == 0 ? 0.0 : (double) count / days);
                })
                .sorted(Comparator.comparingLong(Responses.AnalyticsHabitVO::checkins).reversed()
                        .thenComparing(Responses.AnalyticsHabitVO::id))
                .toList();
        long total = checkins.stream().filter(c -> "done".equals(c.getStatus())).count();
        return new Responses.AnalyticsHabitsVO((long) habits.size(), total,
                habits.size() * days == 0 ? 0.0 : (double) total / (habits.size() * days), items);
    }

    /** 区间新刷题目数 + 当前到期待复习数 */
    private Responses.AnalyticsProblemsVO buildProblems(Window window) {
        long solved = problemMapper.selectCount(new QueryWrapper<Problem>()
                .ge("solved_at", window.start().toString())
                .lt("solved_at", window.endExclusive().toString()));
        String today = LocalDate.now(FieldValueCodec.ZONE).toString();
        long dueReview = problemMapper.selectCount(new QueryWrapper<Problem>()
                .isNotNull("next_review_at")
                .le("next_review_at", today));
        return new Responses.AnalyticsProblemsVO(solved, dueReview);
    }

    /** 区间新增投递数 + 当前各阶段计数（按固定阶段顺序，零计数也返回） */
    private Responses.AnalyticsJobsVO buildJobs(Window window) {
        long applied = jobApplicationMapper.selectCount(new QueryWrapper<JobApplication>()
                .ge("applied_at", window.start().toString())
                .lt("applied_at", window.endExclusive().toString()));
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String stage : JOB_STAGES) {
            counts.put(stage, 0L);
        }
        for (JobApplication job : jobApplicationMapper.selectList(null)) {
            counts.merge(job.getStage(), 1L, Long::sum);
        }
        List<Responses.AnalyticsStageVO> byStage = counts.entrySet().stream()
                .map(e -> new Responses.AnalyticsStageVO(e.getKey(), e.getValue()))
                .toList();
        return new Responses.AnalyticsJobsVO(applied, byStage);
    }

    // ---- 辅助 ----

    private LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (Exception ex) {
            throw BizException.badRequest("anchor 格式必须为 yyyy-MM-dd");
        }
    }

    /** 自然日窗口 [start, endExclusive) */
    private record Window(LocalDate start, LocalDate endExclusive) {
    }

    /** 区间聚合结果 */
    private record Aggregation(
            long completedTasks,
            long focusSeconds,
            long pomodoroCount,
            long activeDays,
            Map<LocalDate, Long> completedByDay,
            Map<LocalDate, Long> focusByDay,
            Map<LocalDate, Long> pomodoroByDay,
            LocalDate bestFocusDate) {
    }
}
