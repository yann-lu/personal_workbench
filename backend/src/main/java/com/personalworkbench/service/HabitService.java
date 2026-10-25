package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Habit;
import com.personalworkbench.entity.HabitCheckin;
import com.personalworkbench.mapper.HabitCheckinMapper;
import com.personalworkbench.mapper.HabitMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 习惯打卡服务：习惯增删 + 每日 done/skip 打卡 + 看板聚合与统计四件套。
 *
 * <p>日期口径统一 Asia/Shanghai（FieldValueCodec.ZONE）；打卡记录 (habit_id, checkin_date) 唯一。
 * done=完成，计入连击与完成率；skip=跳过（生病、不可抗力），连击计算中"透明"——
 * 不增加连击天数，但也不会断签；无记录的日期才会断连击。
 */
@Service
@RequiredArgsConstructor
public class HabitService {

    /** 热力图/强度折线窗口：最近 84 天（12 周） */
    private static final int HEATMAP_DAYS = 84;

    /** 月历矩阵固定 6 行 × 7 列 */
    private static final int MATRIX_CELLS = 42;

    private static final String STATUS_DONE = "done";
    private static final String STATUS_SKIP = "skip";

    /** 允许的颜色取值（同 TagColor 8 色盘） */
    private static final Set<String> ALLOWED_COLORS =
            Set.of("gray", "red", "orange", "amber", "green", "teal", "blue", "purple");

    /** 颜色缺省值 */
    private static final String DEFAULT_COLOR = "gray";

    private final HabitMapper habitMapper;
    private final HabitCheckinMapper habitCheckinMapper;

    /**
     * 习惯看板列表：按创建时间升序，每个习惯组装今日状态、连击、本月次数与近 84 天热力图
     */
    @Transactional(readOnly = true)
    public List<Responses.HabitVO> list() {
        List<Habit> habits = habitMapper.selectList(new QueryWrapper<Habit>()
                .orderByAsc("created_at", "id"));
        if (habits.isEmpty()) {
            return List.of();
        }

        // 一次查出全部习惯的打卡记录，内存按 habit 分组（单人数据量小，思路与 JournalService 聚合一致）
        Map<Long, Map<String, HabitCheckin>> recordsByHabit = habitCheckinMapper.selectList(
                        new QueryWrapper<HabitCheckin>()
                                .in("habit_id", habits.stream().map(Habit::getId).toList()))
                .stream()
                .collect(Collectors.groupingBy(HabitCheckin::getHabitId,
                        Collectors.toMap(HabitCheckin::getCheckinDate, r -> r, (a, b) -> a)));

        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        String monthPrefix = YearMonth.from(today).toString();
        return habits.stream()
                .map(habit -> toVO(habit,
                        recordsByHabit.getOrDefault(habit.getId(), Map.of()), today, monthPrefix))
                .toList();
    }

    /**
     * 创建习惯：name trim 后非空；color 取 8 色盘之一，缺省 gray
     */
    @Transactional
    public Responses.HabitVO create(Requests.HabitCreateRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw BizException.badRequest("名称不能为空");
        }
        String color = request.color() == null || request.color().isBlank()
                ? DEFAULT_COLOR : request.color().trim();
        if (!ALLOWED_COLORS.contains(color)) {
            throw BizException.badRequest("color 仅支持 gray/red/orange/amber/green/teal/blue/purple");
        }
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        Habit habit = new Habit();
        habit.setName(name);
        habit.setColor(color);
        habit.setCreatedAt(now);
        habit.setUpdatedAt(now);
        habitMapper.insert(habit);
        return toVO(habit, Map.of(), LocalDate.now(FieldValueCodec.ZONE),
                YearMonth.from(LocalDate.now(FieldValueCodec.ZONE)).toString());
    }

    /**
     * 删除习惯（@TableLogic 逻辑删；checkin 记录留存无碍，不随删）
     */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        habitMapper.deleteById(id);
    }

    /**
     * 打卡（upsert 幂等）：同一日期重复打卡以最新 status/intensity 覆盖。
     * status=done 时 intensity 取 1-5（可空）；status=skip 时 intensity 强制置空。
     */
    @Transactional
    public Responses.HabitCheckinResp checkin(Long id, Requests.HabitCheckinRequest request) {
        Habit habit = mustGet(id);
        LocalDate date = parseDate(request.date(), "date");
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        if (date.isAfter(today)) {
            throw BizException.badRequest("打卡日期不能晚于今天");
        }
        String status = request.status() == null ? "" : request.status().trim();
        if (!STATUS_DONE.equals(status) && !STATUS_SKIP.equals(status)) {
            throw BizException.badRequest("status 仅支持 done / skip");
        }
        Integer intensity = null;
        if (STATUS_DONE.equals(status) && request.intensity() != null) {
            intensity = request.intensity();
            if (intensity < 1 || intensity > 5) {
                throw BizException.badRequest("intensity 取值范围为 1-5");
            }
        }
        String dateText = date.toString();
        HabitCheckin existing = habitCheckinMapper.selectOne(new QueryWrapper<HabitCheckin>()
                .eq("habit_id", id)
                .eq("checkin_date", dateText));
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        if (existing == null) {
            HabitCheckin record = new HabitCheckin();
            record.setHabitId(id);
            record.setCheckinDate(dateText);
            record.setStatus(status);
            record.setIntensity(intensity);
            record.setCreatedAt(now);
            habitCheckinMapper.insert(record);
        } else {
            existing.setStatus(status);
            existing.setIntensity(intensity);
            habitCheckinMapper.updateById(existing);
        }
        habit.setUpdatedAt(now);
        habitMapper.updateById(habit);
        return new Responses.HabitCheckinResp(dateText, status, intensity);
    }

    /**
     * 取消某日记录（done/skip 一并不留，物理删除）
     */
    @Transactional
    public Responses.HabitCheckinResp uncheck(Long id, Requests.HabitToggleRequest request) {
        mustGet(id);
        LocalDate date = parseDate(request.date(), "date");
        String dateText = date.toString();
        HabitCheckin existing = habitCheckinMapper.selectOne(new QueryWrapper<HabitCheckin>()
                .eq("habit_id", id)
                .eq("checkin_date", dateText));
        if (existing != null) {
            habitCheckinMapper.deleteById(existing.getId());
        }
        return new Responses.HabitCheckinResp(dateText, null, null);
    }

    /**
     * 统计四件套：当前/最长连击、累计数、近 84 天强度折线、周几频率、指定月月历矩阵
     *
     * @param month yyyy-MM，可空=当前月
     */
    @Transactional(readOnly = true)
    public Responses.HabitStatsVO stats(Long id, String month) {
        Habit habit = mustGet(id);
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        Map<String, HabitCheckin> records = habitCheckinMapper.selectList(
                        new QueryWrapper<HabitCheckin>().eq("habit_id", id)).stream()
                .collect(Collectors.toMap(HabitCheckin::getCheckinDate, r -> r, (a, b) -> a));

        YearMonth targetMonth = month == null || month.isBlank()
                ? YearMonth.from(today) : parseMonth(month);

        return new Responses.HabitStatsVO(
                calcStreak(records, today),
                calcBestStreak(records, today),
                records.values().stream().filter(r -> STATUS_DONE.equals(r.getStatus())).count(),
                records.values().stream().filter(r -> STATUS_SKIP.equals(r.getStatus())).count(),
                buildTrend(records, today),
                buildWeekdayFreq(records, today),
                targetMonth.toString(),
                buildMonthMatrix(records, targetMonth));
    }

    // ---- 看板辅助 ----

    /** 实体 + 打卡记录映射 → 看板 VO */
    private Responses.HabitVO toVO(Habit habit, Map<String, HabitCheckin> records,
                                   LocalDate today, String monthPrefix) {
        List<Responses.HabitDayVO> heatmap = new ArrayList<>(HEATMAP_DAYS);
        for (int offset = HEATMAP_DAYS - 1; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            heatmap.add(toDayVO(day, records.get(day.toString())));
        }
        long monthCount = records.values().stream()
                .filter(r -> STATUS_DONE.equals(r.getStatus()) && r.getCheckinDate().startsWith(monthPrefix))
                .count();
        HabitCheckin todayRecord = records.get(today.toString());
        boolean checkedToday = todayRecord != null && STATUS_DONE.equals(todayRecord.getStatus());
        return new Responses.HabitVO(habit.getId(), habit.getName(), habit.getColor(),
                checkedToday, calcStreak(records, today), monthCount, heatmap);
    }

    // ---- 统计计算 ----

    /**
     * 当前连击：今天无记录则从昨天起数（今天尚未打卡不算断）；
     * 往回遍历时 done 计数，skip 跳过不计数也不断签，无记录即终止。
     */
    private int calcStreak(Map<String, HabitCheckin> records, LocalDate today) {
        int streak = 0;
        LocalDate cursor = records.containsKey(today.toString()) ? today : today.minusDays(1);
        while (true) {
            HabitCheckin record = records.get(cursor.toString());
            if (record == null) {
                break;
            }
            if (STATUS_DONE.equals(record.getStatus())) {
                streak++;
            }
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    /**
     * 历史最长连击：从最早一条记录逐日扫到今天；done 累加，skip 不影响，无记录清零。
     * 支持回溯补卡（补的可能早于习惯创建日），故起点取最早记录日期而非创建时间。
     */
    private int calcBestStreak(Map<String, HabitCheckin> records, LocalDate end) {
        if (records.isEmpty()) {
            return 0;
        }
        LocalDate start = records.keySet().stream().min(String::compareTo)
                .map(LocalDate::parse).orElse(end);
        int best = 0;
        int run = 0;
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            HabitCheckin record = records.get(cursor.toString());
            if (record == null) {
                run = 0;
            } else if (STATUS_DONE.equals(record.getStatus())) {
                run++;
                best = Math.max(best, run);
            }
            // skip：run 保持不变
            cursor = cursor.plusDays(1);
        }
        return best;
    }

    /** 近 84 天逐日记录（强度折线用），升序、末位今天 */
    private List<Responses.HabitDayVO> buildTrend(Map<String, HabitCheckin> records, LocalDate today) {
        List<Responses.HabitDayVO> trend = new ArrayList<>(HEATMAP_DAYS);
        for (int offset = HEATMAP_DAYS - 1; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            trend.add(toDayVO(day, records.get(day.toString())));
        }
        return trend;
    }

    /**
     * 周几频率：从最早记录到今天，每个周几（周一=1…周日=7）经过天数上的完成/跳过次数与完成率
     */
    private List<Responses.HabitWeekdayVO> buildWeekdayFreq(
            Map<String, HabitCheckin> records, LocalDate end) {
        if (records.isEmpty()) {
            List<Responses.HabitWeekdayVO> empty = new ArrayList<>(7);
            for (int i = 1; i <= 7; i++) {
                empty.add(new Responses.HabitWeekdayVO(i, 0L, 0L, 0L, 0.0));
            }
            return empty;
        }
        LocalDate start = records.keySet().stream().min(String::compareTo)
                .map(LocalDate::parse).orElse(end);
        long[] done = new long[7];
        long[] skip = new long[7];
        long[] elapsed = new long[7];
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            int idx = cursor.getDayOfWeek().getValue() - 1;
            elapsed[idx]++;
            HabitCheckin record = records.get(cursor.toString());
            if (record != null) {
                if (STATUS_DONE.equals(record.getStatus())) {
                    done[idx]++;
                } else if (STATUS_SKIP.equals(record.getStatus())) {
                    skip[idx]++;
                }
            }
            cursor = cursor.plusDays(1);
        }
        List<Responses.HabitWeekdayVO> result = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            result.add(new Responses.HabitWeekdayVO(i + 1, done[i], skip[i], elapsed[i],
                    elapsed[i] == 0 ? 0.0 : (double) done[i] / elapsed[i]));
        }
        return result;
    }

    /**
     * 月历矩阵：目标月首日对齐到周一，输出固定 6 周 42 格；非本月格子 inMonth=false
     */
    private List<Responses.HabitWeekVO> buildMonthMatrix(
            Map<String, HabitCheckin> records, YearMonth month) {
        LocalDate first = month.atDay(1);
        int pad = first.getDayOfWeek().getValue() - 1;
        LocalDate cursor = first.minusDays(pad);
        List<Responses.HabitWeekVO> weeks = new ArrayList<>(6);
        for (int w = 0; w < MATRIX_CELLS / 7; w++) {
            List<Responses.HabitMatrixCellVO> days = new ArrayList<>(7);
            for (int d = 0; d < 7; d++) {
                HabitCheckin record = records.get(cursor.toString());
                days.add(new Responses.HabitMatrixCellVO(cursor.toString(),
                        YearMonth.from(cursor).equals(month),
                        record == null ? null : record.getStatus(),
                        record == null ? null : record.getIntensity()));
                cursor = cursor.plusDays(1);
            }
            weeks.add(new Responses.HabitWeekVO(days));
        }
        return weeks;
    }

    private Responses.HabitDayVO toDayVO(LocalDate day, HabitCheckin record) {
        return new Responses.HabitDayVO(day.toString(),
                record == null ? null : record.getStatus(),
                record == null ? null : record.getIntensity());
    }

    private Habit mustGet(Long id) {
        Habit habit = habitMapper.selectById(id);
        if (habit == null) {
            throw BizException.notFound("习惯不存在");
        }
        return habit;
    }

    /** 解析 yyyy-MM-dd 日期参数，非法抛 badRequest（写法与 JournalService 一致） */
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

    /** 解析 yyyy-MM 月份参数 */
    private YearMonth parseMonth(String text) {
        try {
            return YearMonth.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("month 格式必须为 yyyy-MM");
        }
    }
}
