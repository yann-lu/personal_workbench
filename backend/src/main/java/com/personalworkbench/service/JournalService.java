package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.JournalEntry;
import com.personalworkbench.entity.PomodoroSession;
import com.personalworkbench.entity.Project;
import com.personalworkbench.entity.Task;
import com.personalworkbench.mapper.JournalEntryMapper;
import com.personalworkbench.mapper.PomodoroSessionMapper;
import com.personalworkbench.mapper.ProjectMapper;
import com.personalworkbench.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 复盘模块：日记与周报。
 *
 * <p>条目存储于 journal_entry（UNIQUE(kind, entry_date)，保存即覆盖）。
 * 汇总数据口径（时区统一 Asia/Shanghai）：
 * <ul>
 *   <li>完成任务 = task.done_at 落在目标窗口 [当日 0 点, 次日 0 点)；done_at 由
 *       TaskService.patchField 在状态进出“已完成(o3)”时维护，存量已完成任务为 NULL（不计入）</li>
 *   <li>专注 = pomodoro_session.started_at 落在同窗口且 status=2（完成）的会话，
 *       时长取 actual_seconds，deleted=0 由 @TableLogic 自动过滤</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class JournalService {

    /** 条目类型：日记 */
    private static final String KIND_DAILY = "daily";
    /** 条目类型：周报 */
    private static final String KIND_WEEKLY = "weekly";
    /** 番茄钟会话状态：完成 */
    private static final int POMODORO_STATUS_FINISHED = 2;
    /** 周报草稿固定覆盖一周：周一到周日 */
    private static final int WEEK_DAYS = 7;
    /** streak 最多往回追溯一年 */
    private static final int STREAK_LOOKBACK_DAYS = 365;

    private final JournalEntryMapper journalEntryMapper;
    private final TaskMapper taskMapper;
    private final PomodoroSessionMapper pomodoroSessionMapper;
    private final ProjectMapper projectMapper;

    /**
     * 按类型 + 月份列出条目（不含正文），entry_date 倒序。
     *
     * @param kind  条目类型：daily/weekly
     * @param month 月份 yyyy-MM，按 entry_date 前缀匹配
     */
    public List<Responses.JournalItemVO> list(String kind, String month) {
        validateKind(kind);
        if (month == null || month.isBlank()) {
            throw BizException.badRequest("month 不能为空");
        }
        YearMonth parsedMonth;
        try {
            parsedMonth = YearMonth.parse(month.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("month 格式必须为 yyyy-MM");
        }
        List<JournalEntry> entries = journalEntryMapper.selectList(new QueryWrapper<JournalEntry>()
                .eq("kind", kind.trim())
                .likeRight("entry_date", parsedMonth.toString())
                .orderByDesc("entry_date"));
        return entries.stream()
                .map(entry -> new Responses.JournalItemVO(entry.getId(), entry.getKind(),
                        entry.getEntryDate(), entry.getTitle(), entry.getUpdatedAt()))
                .toList();
    }

    /** 条目详情（含正文）。 */
    public Responses.JournalDetailVO get(Long id) {
        JournalEntry entry = journalEntryMapper.selectById(id);
        if (entry == null) {
            throw BizException.notFound("日记条目不存在");
        }
        return Responses.JournalDetailVO.of(entry);
    }

    /**
     * 日记页当日上下文：当天完成任务（含项目色）+ 专注秒数/次数汇总。
     *
     * @param date 查询日期 yyyy-MM-dd
     */
    public Responses.JournalContextVO context(String date) {
        LocalDate day = parseDate(date, "date");
        LocalDateTime start = day.atStartOfDay();
        LocalDateTime end = day.plusDays(1).atStartOfDay();

        List<Task> completed = findCompletedTasks(start, end);
        DayFocus focus = new DayFocus();
        for (PomodoroSession session : pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .ge("started_at", start)
                .lt("started_at", end)
                .eq("status", POMODORO_STATUS_FINISHED))) {
            focus.add(session.getActualSeconds());
        }

        List<Responses.JournalTaskVO> completedTasks = toTaskVOs(completed);

        // 激励统计（合并自原战绩模块）：连续产出天数 + 近 7 天完成数
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        Map<LocalDate, Long> dayCounts = loadDayCounts(today.minusDays(STREAK_LOOKBACK_DAYS),
                today.plusDays(1));
        long streak = computeStreak(dayCounts, today, dayCounts.getOrDefault(today, 0L));
        long weekCount = sumRange(dayCounts, today.minusDays(6), today);

        return new Responses.JournalContextVO(day.toString(), (long) completedTasks.size(),
                completedTasks, focus.seconds, focus.count, streak, weekCount);
    }

    /**
     * 周报草稿聚合：周一到周日逐日专注/完成聚合 + 本周完成任务汇总（含项目色）+ 按项目分组计数。
     *
     * @param start 所在周周一，yyyy-MM-dd（必须是周一）
     */
    public Responses.JournalWeekDraftVO weekDraft(String start) {
        LocalDate weekStart = parseDate(start, "start");
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw BizException.badRequest("start 必须是周一");
        }
        LocalDateTime windowStart = weekStart.atStartOfDay();
        LocalDateTime windowEnd = weekStart.plusDays(WEEK_DAYS).atStartOfDay();

        // 一次查整周完成会话，内存按自然日聚合（单人数据量小，思路与 PomodoroService.stats 一致）
        Map<LocalDate, DayFocus> focusByDay = new HashMap<>();
        for (PomodoroSession session : pomodoroSessionMapper.selectList(new QueryWrapper<PomodoroSession>()
                .ge("started_at", windowStart)
                .lt("started_at", windowEnd)
                .eq("status", POMODORO_STATUS_FINISHED))) {
            if (session.getStartedAt() == null) {
                continue;
            }
            focusByDay.computeIfAbsent(session.getStartedAt().toLocalDate(), k -> new DayFocus())
                    .add(session.getActualSeconds());
        }

        List<Task> completed = findCompletedTasks(windowStart, windowEnd);
        Map<LocalDate, Long> completedCountByDay = new HashMap<>();
        for (Task task : completed) {
            if (task.getDoneAt() != null) {
                completedCountByDay.merge(task.getDoneAt().toLocalDate(), 1L, Long::sum);
            }
        }

        // 逐日明细：无数据的天补零，按日期升序；LocalDate.toString() 即 yyyy-MM-dd
        List<Responses.JournalDayVO> days = new ArrayList<>(WEEK_DAYS);
        for (int offset = 0; offset < WEEK_DAYS; offset++) {
            LocalDate date = weekStart.plusDays(offset);
            DayFocus focus = focusByDay.get(date);
            days.add(new Responses.JournalDayVO(date.toString(),
                    focus == null ? 0L : focus.seconds,
                    focus == null ? 0L : focus.count,
                    completedCountByDay.getOrDefault(date, 0L)));
        }

        List<Responses.JournalTaskVO> completedTasks = toTaskVOs(completed);
        return new Responses.JournalWeekDraftVO(weekStart.toString(), days,
                completedTasks, groupByProject(completed));
    }

    /**
     * 保存条目（upsert）：同 (kind, entry_date) 存在则覆盖 title/content，否则新建。
     */
    @Transactional
    public Responses.JournalDetailVO upsert(Requests.JournalUpsertRequest request) {
        String kind = request.kind().trim();
        validateKind(kind);
        LocalDate entryDate = parseDate(request.entryDate(), "entryDate");

        JournalEntry existing = journalEntryMapper.selectOne(new QueryWrapper<JournalEntry>()
                .eq("kind", kind)
                .eq("entry_date", entryDate.toString()));
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        JournalEntry entry = existing == null ? new JournalEntry() : existing;
        entry.setKind(kind);
        entry.setEntryDate(entryDate.toString());
        entry.setTitle(request.title());
        entry.setContent(request.content());
        entry.setImpact(request.impact());
        entry.setEnergy(request.energy());
        entry.setUpdatedAt(now);
        if (existing == null) {
            entry.setCreatedAt(now);
            entry.setDeleted(0);
            journalEntryMapper.insert(entry);
        } else {
            // title 可空，updateById 会忽略 null 字段，这里用 UpdateWrapper 显式 set 保证可清空
            journalEntryMapper.update(null, new UpdateWrapper<JournalEntry>()
                    .eq("id", existing.getId())
                    .set("title", request.title())
                    .set("content", request.content())
                    .set("impact", request.impact())
                    .set("energy", request.energy())
                    .set("updated_at", now));
        }
        return Responses.JournalDetailVO.of(entry);
    }

    // ---- 内部辅助 ----

    /** 查询窗口内完成的任务（done_at 落在 [start, end)），按完成时间升序；deleted=0 由 @TableLogic 自动过滤 */
    private List<Task> findCompletedTasks(LocalDateTime start, LocalDateTime end) {
        return taskMapper.selectList(new QueryWrapper<Task>()
                .ge("done_at", start)
                .lt("done_at", end)
                .orderByAsc("done_at", "id"));
    }

    /** 任务列表 → 带 projectColor 的 VO 列表（顺序保持不变，项目已删除时颜色为 null） */
    private List<Responses.JournalTaskVO> toTaskVOs(List<Task> tasks) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        Map<Long, Project> projects = new HashMap<>();
        projectMapper.selectBatchIds(tasks.stream().map(Task::getProjectId).distinct().toList())
                .forEach(project -> projects.put(project.getId(), project));
        Map<Long, Task> parents = new HashMap<>();
        List<Long> parentIds = tasks.stream().map(Task::getParentId)
                .filter(id -> id != null).distinct().toList();
        if (!parentIds.isEmpty()) {
            taskMapper.selectBatchIds(parentIds).forEach(parent -> parents.put(parent.getId(), parent));
        }
        return tasks.stream()
                .map(task -> {
                    Project project = projects.get(task.getProjectId());
                    Task parent = task.getParentId() == null ? null : parents.get(task.getParentId());
                    return new Responses.JournalTaskVO(task.getId(), task.getProjectId(), task.getTitle(),
                            project == null ? null : project.getColor(), task.getDoneAt(),
                            task.getParentId(), parent == null ? null : parent.getTitle());
                })
                .toList();
    }

    /** 查询窗口内每天完成任务数（只取 done_at 列，个人量级内一次查全） */
    private Map<LocalDate, Long> loadDayCounts(LocalDate start, LocalDate endExclusive) {
        List<Task> tasks = taskMapper.selectList(new QueryWrapper<Task>()
                .select("done_at")
                .ge("done_at", start.atStartOfDay())
                .lt("done_at", endExclusive.atStartOfDay()));
        Map<LocalDate, Long> counts = new HashMap<>();
        for (Task task : tasks) {
            if (task.getDoneAt() != null) {
                counts.merge(task.getDoneAt().toLocalDate(), 1L, Long::sum);
            }
        }
        return counts;
    }

    private long sumRange(Map<LocalDate, Long> dayCounts, LocalDate start, LocalDate end) {
        long sum = 0;
        for (LocalDate day = end; !day.isBefore(start); day = day.minusDays(1)) {
            sum += dayCounts.getOrDefault(day, 0L);
        }
        return sum;
    }

    /**
     * 连续产出天数：今天有完成则从今天起算，否则从昨天起算（今天还没动手不算断），
     * 逐天回退直到遇到 0 完成。
     */
    private long computeStreak(Map<LocalDate, Long> dayCounts, LocalDate today, long todayCount) {
        LocalDate cursor = todayCount > 0 ? today : today.minusDays(1);
        long streak = 0;
        LocalDate earliest = today.minusDays(STREAK_LOOKBACK_DAYS);
        while (!cursor.isBefore(earliest) && dayCounts.getOrDefault(cursor, 0L) > 0) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    /** 本周完成任务按项目分组计数：按 count 降序、projectId 升序，保证顺序稳定 */
    private List<Responses.JournalProjectVO> groupByProject(List<Task> tasks) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Task task : tasks) {
            counts.merge(task.getProjectId(), 1L, Long::sum);
        }
        if (counts.isEmpty()) {
            return List.of();
        }
        Map<Long, Project> projects = new HashMap<>();
        projectMapper.selectBatchIds(counts.keySet())
                .forEach(project -> projects.put(project.getId(), project));
        return counts.entrySet().stream()
                .map(entry -> {
                    Project project = projects.get(entry.getKey());
                    return new Responses.JournalProjectVO(entry.getKey(),
                            project == null ? null : project.getName(),
                            project == null ? null : project.getColor(),
                            entry.getValue());
                })
                .sorted(Comparator.comparingLong(Responses.JournalProjectVO::count).reversed()
                        .thenComparing(Responses.JournalProjectVO::projectId))
                .toList();
    }

    /** 校验条目类型：仅支持 daily/weekly */
    private void validateKind(String kind) {
        if (!KIND_DAILY.equals(kind) && !KIND_WEEKLY.equals(kind)) {
            throw BizException.badRequest("kind 仅支持 daily/weekly");
        }
    }

    /** 解析 yyyy-MM-dd 日期参数，非法抛 badRequest */
    private LocalDate parseDate(String text, String paramName) {
        if (text == null || text.isBlank()) {
            throw BizException.badRequest(paramName + " 不能为空");
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(paramName + " 格式必须为 yyyy-MM-dd");
        }
    }

    /** 单窗口专注聚合器：净专注秒数 + 完成会话次数（与 PomodoroService.Totals 同思路） */
    private static final class DayFocus {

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
