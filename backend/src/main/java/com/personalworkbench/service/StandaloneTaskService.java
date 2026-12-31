package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Field;
import com.personalworkbench.entity.InboxTask;
import com.personalworkbench.entity.Project;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.InboxTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 无项目的今日独立任务：复用既有 inbox_task 表，不建立虚拟项目，
 * 也不复制项目任务。安排日期为空的行仍是原收件箱捕获物。
 *
 * @author luyan
 */
@Service
@RequiredArgsConstructor
public class StandaloneTaskService {
    private static final DateTimeFormatter OUTPUT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    private static final Set<String> CATEGORIES = Set.of("temp", "test", "followup");

    private final InboxTaskMapper inboxTaskMapper;
    private final ProjectService projectService;
    private final TaskService taskService;
    private final FieldMapper fieldMapper;

    /** 今日各分组：逾期遗留、今天、之后、今天已完成。 */
    public record TodayBuckets(
            List<Responses.StandaloneTaskVO> overdue,
            List<Responses.StandaloneTaskVO> today,
            List<Responses.StandaloneTaskVO> upcoming,
            List<Responses.StandaloneTaskVO> completed) {
    }

    @Transactional
    public Responses.StandaloneTaskVO create(Requests.StandaloneTaskRequest request) {
        InboxTask item = new InboxTask();
        item.setTitle(requiredTitle(request.title()));
        item.setScheduledDate(request.scheduledDate() == null || request.scheduledDate().isBlank()
                ? LocalDate.now(FieldValueCodec.ZONE).toString()
                : validDate(request.scheduledDate()));
        item.setCategory(validCategory(request.category()));
        item.setDone(0);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        item.setCreatedAt(now);
        item.setUpdatedAt(now);
        inboxTaskMapper.insert(item);
        return toVO(item);
    }

    /**
     * 编辑标题、日期或分类。scheduledDate 为空表示移出安排、放回收件箱；
     * 已转换为项目任务或已弃置的记录不允许在此修改。
     */
    @Transactional
    public Responses.StandaloneTaskVO update(Long id, Requests.StandaloneTaskRequest request) {
        InboxTask item = mustGet(id);
        if (item.getDone() != null && item.getDone() == 1) {
            throw BizException.badRequest("该记录已处理或已关联项目，不能作为独立任务编辑");
        }
        item.setTitle(requiredTitle(request.title()));
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        if (request.scheduledDate() == null || request.scheduledDate().isBlank()) {
            item.setScheduledDate(null);
            item.setCategory(null);
            item.setCompletedAt(null);
        } else {
            item.setScheduledDate(validDate(request.scheduledDate()));
            item.setCategory(validCategory(request.category()));
        }
        item.setUpdatedAt(now);
        inboxTaskMapper.update(null, new UpdateWrapper<InboxTask>()
                .eq("id", id)
                .set("title", item.getTitle())
                .set("scheduled_date", item.getScheduledDate())
                .set("category", item.getCategory())
                .set("completed_at", item.getCompletedAt())
                .set("updated_at", now));
        return toVO(item);
    }

    @Transactional
    public Responses.StandaloneTaskVO complete(Long id) {
        InboxTask item = mustScheduledActive(id);
        if (item.getCompletedAt() == null) {
            LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
            item.setCompletedAt(now);
            item.setUpdatedAt(now);
            inboxTaskMapper.updateById(item);
        }
        return toVO(item);
    }

    @Transactional
    public Responses.StandaloneTaskVO reopen(Long id) {
        InboxTask item = mustScheduledActive(id);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        inboxTaskMapper.update(null, new UpdateWrapper<InboxTask>()
                .eq("id", id)
                .set("completed_at", null)
                .set("updated_at", now));
        item.setCompletedAt(null);
        item.setUpdatedAt(now);
        return toVO(item);
    }

    /**
     * 将已安排的独立任务关联到已有项目：创建真实项目任务并保留原安排日期为截止日期，
     * 原独立任务标记为已处理，避免今日页同时出现两条重复记录。
     */
    @Transactional
    public Responses.StandaloneConvertResp convert(Long id, Long projectId) {
        InboxTask item = mustScheduledActive(id);
        if (item.getScheduledDate() == null) {
            throw BizException.badRequest("未定日期的记录请在收件箱中转为项目任务");
        }
        Project project = projectService.getById(projectId);
        if (project.getArchived() != null && project.getArchived() == 1) {
            throw BizException.badRequest("项目已归档，无法关联任务");
        }
        Responses.TaskRowVO task = taskService.createTask(projectId,
                new Requests.TaskCreateRequest(item.getTitle(), null, null));
        Field dueField = fieldMapper.selectOne(new QueryWrapper<Field>()
                .eq("project_id", projectId)
                .eq("is_builtin", 1)
                .eq("name", "due_date"));
        if (dueField != null) {
            taskService.patchField(task.getId(), dueField.getId(), item.getScheduledDate());
        }
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        item.setDone(1);
        item.setConvertedProjectId(projectId);
        item.setConvertedTaskId(task.getId());
        item.setUpdatedAt(now);
        inboxTaskMapper.updateById(item);
        return new Responses.StandaloneConvertResp(task.getId(), projectId);
    }

    @Transactional(readOnly = true)
    public TodayBuckets todayBuckets(LocalDate today) {
        String todayText = today.toString();
        List<InboxTask> active = inboxTaskMapper.selectList(new QueryWrapper<InboxTask>()
                .eq("done", 0)
                .isNotNull("scheduled_date")
                .isNull("completed_at")
                .orderByAsc("scheduled_date", "id"));
        List<Responses.StandaloneTaskVO> overdue = new ArrayList<>();
        List<Responses.StandaloneTaskVO> todayList = new ArrayList<>();
        List<Responses.StandaloneTaskVO> upcoming = new ArrayList<>();
        for (InboxTask item : active) {
            String date = item.getScheduledDate();
            if (date == null) {
                continue;
            }
            if (date.compareTo(todayText) < 0) {
                overdue.add(toVO(item));
            } else if (date.equals(todayText)) {
                todayList.add(toVO(item));
            } else {
                upcoming.add(toVO(item));
            }
        }
        LocalDateTime start = today.atStartOfDay();
        LocalDateTime end = today.plusDays(1).atStartOfDay();
        List<Responses.StandaloneTaskVO> completed = inboxTaskMapper.selectList(new QueryWrapper<InboxTask>()
                        .eq("done", 0)
                        .isNotNull("scheduled_date")
                        .ge("completed_at", start)
                        .lt("completed_at", end)
                        .orderByDesc("completed_at", "id"))
                .stream()
                .map(this::toVO)
                .toList();
        return new TodayBuckets(overdue, todayList, upcoming, completed);
    }

    private InboxTask mustGet(Long id) {
        InboxTask item = inboxTaskMapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("独立任务不存在");
        }
        return item;
    }

    private InboxTask mustScheduledActive(Long id) {
        InboxTask item = mustGet(id);
        if (item.getDone() != null && item.getDone() == 1) {
            throw BizException.badRequest("该记录已处理或已关联项目");
        }
        if (item.getScheduledDate() == null || item.getScheduledDate().isBlank()) {
            throw BizException.badRequest("该记录尚未安排到今日或指定日期");
        }
        return item;
    }

    private String requiredTitle(String value) {
        String title = value == null ? "" : value.trim();
        if (title.isEmpty()) {
            throw BizException.badRequest("标题不能为空");
        }
        if (title.length() > 512) {
            throw BizException.badRequest("标题不能超过 512 字符");
        }
        return title;
    }

    private String validDate(String value) {
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("日期格式应为 yyyy-MM-dd");
        }
    }

    private String validCategory(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String category = value.trim();
        if (!CATEGORIES.contains(category)) {
            throw BizException.badRequest("分类仅支持 temp / test / followup");
        }
        return category;
    }

    private Responses.StandaloneTaskVO toVO(InboxTask item) {
        LocalDateTime completed = item.getCompletedAt();
        return new Responses.StandaloneTaskVO(item.getId(), item.getTitle(), item.getScheduledDate(),
                item.getCategory(), completed != null,
                completed == null ? null
                        : completed.atZone(FieldValueCodec.ZONE).format(OUTPUT_DATE));
    }
}
