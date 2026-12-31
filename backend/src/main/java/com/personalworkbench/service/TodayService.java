package com.personalworkbench.service;

import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.mapper.TaskMapper;
import com.personalworkbench.mapper.TaskMapper.TodayRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 今日视图：跨项目聚合「逾期」与「今日到期」且未完成的任务。
 *
 * <p>口径（与 TaskService#applyDateCond 的 dateWithin、FieldValueCodec 的"今天"一致）：
 * 以 Asia/Shanghai 的 LocalDate.now 为自然日；窗口参数格式化成
 * {@code yyyy-MM-dd HH:mm:ss} 与 value_date 物理存储文本直接比较（等价于时间比较）。
 * 完成态按各项目 status 选项的 role=done 配置判定，未设置状态视为未完成。
 */
@Service
@RequiredArgsConstructor
public class TodayService {

    /** value_date 物理存储格式，与 SQLite JDBC date_string_format（application.yml）一致 */
    private static final DateTimeFormatter STORE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 对外输出格式，对齐 FieldValueCodec 对 date 字段值的归一化输出（JacksonConfig 同款） */
    private static final DateTimeFormatter OUTPUT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    /** 逾期查询的过去起点（epoch），任何真实截止日期都晚于它 */
    private static final String EPOCH_START = "1970-01-01 00:00:00";

    private final TaskMapper taskMapper;
    private final StatusFieldSupport statusFieldSupport;
    private final StandaloneTaskService standaloneTaskService;

    /**
     * 今日视图聚合结果。
     * 逾期 = 截止日期在 [1970-01-01, 今天 0 点) 且未完成；
     * 今日 = 截止日期在 [今天 0 点, 明天 0 点) 且未完成。
     */
    @Transactional(readOnly = true)
    public Responses.TodayVO today() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();
        String storeStart = todayStart.format(STORE_FORMAT);
        String storeEnd = tomorrowStart.format(STORE_FORMAT);
        List<Responses.TodayTaskVO> overdue = toVOs(taskMapper.selectTodayTasks(EPOCH_START, storeStart), true);
        List<Responses.TodayTaskVO> todayList = toVOs(taskMapper.selectTodayTasks(storeStart, storeEnd), true);
        List<Responses.TodayTaskVO> completedProject = toVOs(
                taskMapper.selectCompletedTodayTasks(storeStart, storeEnd), false);
        StandaloneTaskService.TodayBuckets standalone = standaloneTaskService.todayBuckets(today);
        return new Responses.TodayVO(overdue, todayList, standalone.overdue(), standalone.today(),
                standalone.upcoming(), standalone.completed(), completedProject);
    }

    /** 查询行 → VO：剔除处于项目完成选项（role=done）的任务；id/projectId 保持 Long，与现有 VO 约定一致 */
    private List<Responses.TodayTaskVO> toVOs(List<TodayRow> rows, boolean filterDone) {
        return rows.stream()
                .filter(row -> !filterDone || isNotDone(row))
                .map(row -> {
                    String doneOptionId = statusFieldSupport.optionIdByRole(
                            row.getOptionsJson(), StatusFieldSupport.ROLE_DONE);
                    String todoOptionId = statusFieldSupport.optionIdByRole(
                            row.getOptionsJson(), StatusFieldSupport.ROLE_TODO);
                    return new Responses.TodayTaskVO(row.getId(), row.getProjectId(), row.getProjectColor(),
                            row.getTitle(), row.getStatusFieldId(), doneOptionId, todoOptionId,
                            formatDueDate(row.getValueDate()));
                })
                .toList();
    }

    private boolean isNotDone(TodayRow row) {
        String doneOptionId = statusFieldSupport.optionIdByRole(
                row.getOptionsJson(), StatusFieldSupport.ROLE_DONE);
        return doneOptionId == null || !doneOptionId.equals(row.getStatusOptionIds());
    }

    /**
     * value_date 存储文本（yyyy-MM-dd HH:mm:ss，Asia/Shanghai 墙上时间）→ ISO 带偏移输出
     * （yyyy-MM-dd'T'HH:mm:ssXXX，如 2026-10-04T00:00:00+08:00），与字段值的 date 输出一致；
     * 解析失败时原样返回（防御异常历史数据，不阻断整个视图）。
     */
    private String formatDueDate(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(stored, STORE_FORMAT).atZone(FieldValueCodec.ZONE).format(OUTPUT_DATE);
        } catch (DateTimeParseException ex) {
            return stored;
        }
    }
}
