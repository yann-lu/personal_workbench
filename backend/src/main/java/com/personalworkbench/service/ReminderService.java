package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.personalworkbench.common.BizException;
import com.personalworkbench.config.ReminderProps;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.DailyPlan;
import com.personalworkbench.entity.Field;
import com.personalworkbench.entity.Project;
import com.personalworkbench.entity.Task;
import com.personalworkbench.entity.TaskFieldValue;
import com.personalworkbench.mapper.DailyPlanMapper;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.ProjectMapper;
import com.personalworkbench.mapper.TaskFieldValueMapper;
import com.personalworkbench.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 每日计划（定时提醒）核心逻辑，规则与用户确认如下：
 *
 * <ul>
 *     <li>「工作」项目的任务只在周一至周五出现，条数不固定，由用户自己在工作台维护——
 *     本服务只列出候选并提醒，绝不代选；</li>
 *     <li>非工作额度：工作日 = 主线 1 条 + 当日轮换各 1 条；周末 = 主线 2 条 + 轮换池各项目 1 条；</li>
 *     <li>选中的任务自动把截止日期钉到今天（幂等），从而出现在工作台「今日」视图；</li>
 *     <li>晚上统计今日到期任务的完成度，并给出唯一「今晚聚焦」（主线优先）。</li>
 * </ul>
 *
 * <p>挑选只依赖 task/project/field/task_field_value 四张表的只读查询，
 * 业务写入只有选中任务的 due_date 和 daily_plan 本身。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReminderService {

    public static final String KIND_MORNING = "morning";
    public static final String KIND_EVENING = "evening";

    /** 周末主线挑选条数（工作日固定 1 条） */
    private static final int WEEKEND_MAINLINE_COUNT = 2;

    private final ReminderProps props;
    private final TaskMapper taskMapper;
    private final ProjectMapper projectMapper;
    private final FieldMapper fieldMapper;
    private final TaskFieldValueMapper taskFieldValueMapper;
    private final DailyPlanMapper dailyPlanMapper;
    private final TaskService taskService;
    private final StatusFieldSupport statusFieldSupport;
    private final ObjectMapper objectMapper;

    // ---- 对外入口 ----

    /**
     * 今日计划（GET /api/daily-plans/today）。
     * 早上计划缺失时懒生成，兜住服务器重启错过 9:00 的情况；晚上计划只在天黑后懒生成。
     */
    @Transactional
    public Responses.DailyPlanTodayVO getToday() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        if (props.isEnabled()) {
            if (find(today, KIND_MORNING) == null) {
                runMorning();
            }
            if (find(today, KIND_EVENING) == null && isPastEvening()) {
                runEvening();
            }
        }
        return new Responses.DailyPlanTodayVO(toVO(find(today, KIND_MORNING)), toVO(find(today, KIND_EVENING)));
    }

    /** 手动强制重算（POST /api/daily-plans/generate/{kind}），不受 enabled 开关限制 */
    @Transactional
    public Responses.DailyPlanVO generate(String kind) {
        if (KIND_MORNING.equals(kind)) {
            return toVO(runMorning());
        }
        if (KIND_EVENING.equals(kind)) {
            return toVO(runEvening());
        }
        throw BizException.badRequest("kind 只能是 morning/evening");
    }

    /** 生成早上计划：挑选任务、钉截止日期、工作区候选与 WIP 提醒 */
    public synchronized DailyPlan runMorning() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        boolean weekend = isWeekend(today);
        ReminderContext ctx = new ReminderContext();

        List<TaskView> picks = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        LinkedHashSet<Long> used = new LinkedHashSet<>();

        // 主线：工作日 1 条，周末 2 条；先挑进行中，其次按排序补第一个未完成（父任务下沉到子任务）
        List<TaskView> mainlineTop = ctx.topLevelByProject.get(props.getMainlineProject());
        if (mainlineTop != null) {
            int count = weekend ? WEEKEND_MAINLINE_COUNT : 1;
            for (int i = 0; i < count; i++) {
                TaskView pick = ctx.pickOne(mainlineTop, used, true);
                if (pick == null) {
                    pick = ctx.pickOne(mainlineTop, used, false);
                }
                if (pick == null) {
                    break;
                }
                picks.add(pick);
                reasons.add("主线");
                used.add(pick.task().getId());
            }
        }

        // 轮换：工作日取当天命中的轮换项目，周末取整个轮换池（去重保序），各挑第一条未完成
        List<String> rotationProjects = weekend ? rotationPool() : todayRotation(today);
        for (String projectName : rotationProjects) {
            if (projectName.equals(props.getMainlineProject())) {
                continue; // 主线已覆盖，避免同一项目挑两条
            }
            List<TaskView> topLevel = ctx.topLevelByProject.get(projectName);
            if (topLevel == null) {
                log.warn("轮换项目[{}]不存在或已归档", projectName);
                continue;
            }
            TaskView pick = ctx.pickOne(topLevel, used, false);
            if (pick == null) {
                log.warn("轮换项目[{}]没有可挑的未完成任务", projectName);
                continue;
            }
            picks.add(pick);
            reasons.add("轮换");
            used.add(pick.task().getId());
        }

        // 钉截止日期：已是今天则跳过，保证重复执行幂等
        for (TaskView pick : picks) {
            pinDueToday(ctx, pick, today);
        }

        ObjectNode content = objectMapper.createObjectNode();
        content.put("weekend", weekend);
        ArrayNode pickNodes = content.putArray("picks");
        for (int i = 0; i < picks.size(); i++) {
            TaskView pick = picks.get(i);
            ObjectNode node = pickNodes.addObject();
            node.put("taskId", pick.task().getId());
            node.put("projectId", pick.task().getProjectId());
            node.put("projectName", ctx.projectName(pick.task().getProjectId()));
            node.put("title", pick.task().getTitle());
            node.put("reason", reasons.get(i));
        }
        // 工作区候选只在周一至周五出现；周末按约定不出任何工作提醒
        if (!weekend) {
            ObjectNode work = content.putObject("work");
            work.put("remindText", "请到任务模块维护今天要做的任务：把截止日期设为今天即可，条数不固定，中途随时可添加。");
            ArrayNode candidates = work.putArray("candidates");
            for (TaskView t : ctx.workCandidates(today)) {
                ObjectNode node = candidates.addObject();
                node.put("taskId", t.task().getId());
                node.put("projectId", t.task().getProjectId());
                node.put("title", t.task().getTitle());
                node.put("doing", t.isDoing());
            }
            if (ctx.doingCount > props.getWipLimit()) {
                ObjectNode wip = content.putObject("wip");
                wip.put("count", ctx.doingCount);
                wip.put("limit", props.getWipLimit());
                ArrayNode tasks = wip.putArray("tasks");
                for (TaskView t : ctx.doingTasks) {
                    ObjectNode node = tasks.addObject();
                    node.put("taskId", t.task().getId());
                    node.put("projectId", t.task().getProjectId());
                    node.put("projectName", ctx.projectName(t.task().getProjectId()));
                    node.put("title", t.task().getTitle());
                }
            }
        }
        return upsert(KIND_MORNING, today, content);
    }

    /** 生成晚上计划：今日到期任务完成度统计 + 唯一「今晚聚焦」 */
    public synchronized DailyPlan runEvening() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        ReminderContext ctx = new ReminderContext();

        // 今日到期任务按项目分组统计（含工作区，反映全天全貌）
        Map<Long, List<TaskView>> dueByProject = new LinkedHashMap<>();
        for (TaskView t : ctx.allTasks) {
            if (today.equals(t.dueDate())) {
                dueByProject.computeIfAbsent(t.task().getProjectId(), k -> new ArrayList<>()).add(t);
            }
        }
        ObjectNode content = objectMapper.createObjectNode();
        ArrayNode byProject = content.putArray("byProject");
        for (Map.Entry<Long, List<TaskView>> entry : dueByProject.entrySet()) {
            ObjectNode node = byProject.addObject();
            node.put("projectName", ctx.projectName(entry.getKey()));
            node.put("done", entry.getValue().stream().filter(TaskView::isDone).count());
            node.put("total", entry.getValue().size());
        }

        // 今晚聚焦：今日到期的非工作未完成任务里选 1 条，主线优先，主线里进行中优先
        List<TaskView> focusPool = new ArrayList<>();
        for (TaskView t : ctx.allTasks) {
            if (today.equals(t.dueDate()) && !t.isDone() && !ctx.isExcluded(t.task().getProjectId())) {
                focusPool.add(t);
            }
        }
        content.put("allDone", focusPool.isEmpty());
        TaskView focus = pickFocus(focusPool, ctx);
        if (focus != null) {
            ObjectNode node = content.putObject("focus");
            node.put("taskId", focus.task().getId());
            node.put("projectId", focus.task().getProjectId());
            node.put("projectName", ctx.projectName(focus.task().getProjectId()));
            node.put("title", focus.task().getTitle());
        }
        return upsert(KIND_EVENING, today, content);
    }

    // ---- 写入 ----

    private void pinDueToday(ReminderContext ctx, TaskView pick, LocalDate today) {
        Field dueField = ctx.dueFieldByProject.get(pick.task().getProjectId());
        if (dueField == null) {
            log.warn("项目[{}]没有 due_date 字段，跳过钉截止日期", ctx.projectName(pick.task().getProjectId()));
            return;
        }
        if (today.equals(pick.dueDate())) {
            return;
        }
        taskService.patchField(pick.task().getId(), dueField.getId(), today.toString());
    }

    private DailyPlan upsert(String kind, LocalDate date, ObjectNode content) {
        String json = content.toString();
        DailyPlan existing = find(date, kind);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        DailyPlan entry = existing == null ? new DailyPlan() : existing;
        entry.setKind(kind);
        entry.setPlanDate(date.toString());
        entry.setContent(json);
        entry.setUpdatedAt(now);
        if (existing == null) {
            entry.setCreatedAt(now);
            entry.setDeleted(0);
            dailyPlanMapper.insert(entry);
        } else {
            dailyPlanMapper.update(null, new UpdateWrapper<DailyPlan>()
                    .eq("id", existing.getId())
                    .set("content", json)
                    .set("updated_at", now));
        }
        return entry;
    }

    private DailyPlan find(LocalDate date, String kind) {
        return dailyPlanMapper.selectOne(new QueryWrapper<DailyPlan>()
                .eq("kind", kind)
                .eq("plan_date", date.toString()));
    }

    // ---- 上下文与挑选 ----

    /** 任务视图：把散落在 task_field_value 里的状态/截止日期摊平到一条上 */
    private record TaskView(Task task, String statusOptionId, String todoOptionId, String doneOptionId,
                            LocalDate dueDate) {

        boolean isDone() {
            return statusOptionId != null && statusOptionId.equals(doneOptionId);
        }

        /** 状态为空视为待办（新建任务未设置状态） */
        boolean isTodo() {
            return statusOptionId == null || statusOptionId.equals(todoOptionId);
        }

        /** 既非完成也非待办：进行中/待上线等中间态 */
        boolean isDoing() {
            return !isDone() && !isTodo();
        }
    }

    /** 一次装载、多次使用的只读上下文（非静态内部类以便直接使用 props 与 statusFieldSupport） */
    private class ReminderContext {
        final Map<Long, Project> projectById = new HashMap<>();
        final List<Long> projectOrder = new ArrayList<>();
        final Map<Long, Field> statusFieldByProject = new HashMap<>();
        final Map<Long, Field> dueFieldByProject = new HashMap<>();
        final List<TaskView> allTasks = new ArrayList<>();
        final Map<Long, List<TaskView>> childrenByParent = new HashMap<>();
        final Map<String, List<TaskView>> topLevelByProject = new HashMap<>();
        final List<TaskView> doingTasks = new ArrayList<>();
        int doingCount = 0;

        ReminderContext() {
            List<Project> projects = projectMapper.selectList(new QueryWrapper<Project>()
                    .eq("archived", 0).orderByAsc("sort", "id"));
            List<Task> tasks = taskMapper.selectList(new QueryWrapper<Task>().orderByAsc("sort", "id"));
            List<Field> fields = fieldMapper.selectList(null);
            List<TaskFieldValue> values = taskFieldValueMapper.selectList(null);

            for (Project p : projects) {
                projectById.put(p.getId(), p);
                projectOrder.add(p.getId());
            }
            for (Field f : fields) {
                if (f.getIsBuiltin() == null || f.getIsBuiltin() != 1) {
                    continue;
                }
                if ("status".equals(f.getName())) {
                    statusFieldByProject.put(f.getProjectId(), f);
                } else if ("due_date".equals(f.getName())) {
                    dueFieldByProject.put(f.getProjectId(), f);
                }
            }
            Map<Long, Map<Long, TaskFieldValue>> valuesByTask = new HashMap<>();
            for (TaskFieldValue v : values) {
                valuesByTask.computeIfAbsent(v.getTaskId(), k -> new HashMap<>()).put(v.getFieldId(), v);
            }
            for (Task task : tasks) {
                Field statusField = statusFieldByProject.get(task.getProjectId());
                Map<Long, TaskFieldValue> taskValues = valuesByTask.getOrDefault(task.getId(), Map.of());
                TaskFieldValue statusValue = statusField == null ? null : taskValues.get(statusField.getId());
                Field dueField = dueFieldByProject.get(task.getProjectId());
                TaskFieldValue dueValue = dueField == null ? null : taskValues.get(dueField.getId());
                TaskView view = new TaskView(task,
                        statusValue == null ? null : statusValue.getValueOptionIds(),
                        statusFieldSupport.optionIdByRole(statusField, StatusFieldSupport.ROLE_TODO),
                        statusFieldSupport.optionIdByRole(statusField, StatusFieldSupport.ROLE_DONE),
                        dueValue == null || dueValue.getValueDate() == null ? null
                                : dueValue.getValueDate().toLocalDate());
                allTasks.add(view);
                if (task.getParentId() == null) {
                    topLevelByProject.computeIfAbsent(projectName(task.getProjectId()), k -> new ArrayList<>())
                            .add(view);
                } else {
                    childrenByParent.computeIfAbsent(task.getParentId(), k -> new ArrayList<>()).add(view);
                }
                if (view.isDoing()) {
                    doingTasks.add(view);
                    doingCount++;
                }
            }
        }

        String projectName(Long projectId) {
            Project p = projectById.get(projectId);
            return p == null ? "?" : p.getName();
        }

        boolean isExcluded(Long projectId) {
            return props.getExcludedProjects().contains(projectName(projectId));
        }

        /**
         * 从项目顶层任务里挑一条：doingOnly 时只挑「进行中」的可动手任务，
         * 否则按排序取第一个未完成；父任务下沉到子任务（先进行中，再未完成）；已挑过/全完成返回 null。
         */
        TaskView pickOne(List<TaskView> topLevel, LinkedHashSet<Long> used, boolean doingOnly) {
            for (TaskView t : topLevel) {
                TaskView actionable = actionableOf(t);
                if (actionable == null || used.contains(actionable.task().getId())) {
                    continue;
                }
                if (doingOnly && !actionable.isDoing()) {
                    continue;
                }
                return actionable;
            }
            return null;
        }

        /** 父任务下沉：取第一个进行中的子任务，否则第一个未完成子任务；子任务全部完成返回 null */
        TaskView actionableOf(TaskView t) {
            List<TaskView> children = childrenByParent.get(t.task().getId());
            if (children == null || children.isEmpty()) {
                return t.isDone() ? null : t;
            }
            TaskView pick = children.stream().filter(TaskView::isDoing).findFirst().orElse(null);
            if (pick == null) {
                pick = children.stream().filter(c -> !c.isDone()).findFirst().orElse(null);
            }
            return pick;
        }

        /** 工作区候选（周一至周五）：排除项目里进行中或今日到期的任务，提醒用户自己维护 */
        List<TaskView> workCandidates(LocalDate today) {
            List<TaskView> result = new ArrayList<>();
            for (Long projectId : projectOrder) {
                if (!isExcluded(projectId)) {
                    continue;
                }
                for (TaskView t : allTasks) {
                    if (projectId.equals(t.task().getProjectId())
                            && (t.isDoing() || today.equals(t.dueDate()))) {
                        result.add(t);
                    }
                }
            }
            return result;
        }
    }

    private boolean isWeekend(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    /** 聚焦挑选：主线进行中 → 主线任意未完成 → 其余未完成里第一条 */
    private TaskView pickFocus(List<TaskView> focusPool, ReminderContext ctx) {
        if (focusPool.isEmpty()) {
            return null;
        }
        TaskView mainlineDoing = focusPool.stream()
                .filter(t -> t.isDoing() && props.getMainlineProject().equals(ctx.projectName(t.task().getProjectId())))
                .findFirst().orElse(null);
        if (mainlineDoing != null) {
            return mainlineDoing;
        }
        TaskView mainlineAny = focusPool.stream()
                .filter(t -> props.getMainlineProject().equals(ctx.projectName(t.task().getProjectId())))
                .findFirst().orElse(null);
        return mainlineAny != null ? mainlineAny : focusPool.get(0);
    }

    /** 当天轮换项目：命中 days 的规则里按顺序取 */
    private List<String> todayRotation(LocalDate today) {
        int dow = today.getDayOfWeek().getValue();
        List<String> result = new ArrayList<>();
        for (ReminderProps.RotationRule rule : props.getRotation()) {
            if (rule.getDays().contains(dow)) {
                result.addAll(rule.getProjects());
            }
        }
        return result;
    }

    /** 周末轮换池：所有规则里出现过的项目，去重保序 */
    private List<String> rotationPool() {
        LinkedHashSet<String> pool = new LinkedHashSet<>();
        for (ReminderProps.RotationRule rule : props.getRotation()) {
            pool.addAll(rule.getProjects());
        }
        return new ArrayList<>(pool);
    }

    /** 已过晚上触发时间（用于懒生成 evening），cron 第 3 位是小时 */
    private boolean isPastEvening() {
        try {
            int hour = Integer.parseInt(props.getEveningCron().split(" ")[2]);
            return LocalDateTime.now(FieldValueCodec.ZONE).getHour() >= hour;
        } catch (Exception ex) {
            log.warn("无法解析 evening-cron[{}]，按 19 点判断", props.getEveningCron());
            return LocalDateTime.now(FieldValueCodec.ZONE).getHour() >= 19;
        }
    }

    private Responses.DailyPlanVO toVO(DailyPlan plan) {
        if (plan == null) {
            return null;
        }
        JsonNode content;
        try {
            content = objectMapper.readTree(plan.getContent());
        } catch (Exception ex) {
            log.error("每日计划[{}] content 不是合法 JSON", plan.getId(), ex);
            content = objectMapper.createObjectNode();
        }
        return new Responses.DailyPlanVO(plan.getId(), plan.getKind(), plan.getPlanDate(),
                plan.getUpdatedAt(), content);
    }
}
