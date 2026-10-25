package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.TaskQuery;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Field;
import com.personalworkbench.entity.Project;
import com.personalworkbench.entity.Task;
import com.personalworkbench.entity.TaskFieldValue;
import com.personalworkbench.entity.View;
import com.personalworkbench.entity.TaskContent;
import com.personalworkbench.mapper.TaskContentMapper;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.TaskFieldValueMapper;
import com.personalworkbench.mapper.TaskMapper;
import com.personalworkbench.mapper.ViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskMapper taskMapper;
    private final TaskFieldValueMapper valueMapper;
    private final FieldMapper fieldMapper;
    private final ViewMapper viewMapper;
    private final TaskContentMapper contentMapper;
    private final ProjectService projectService;
    private final FieldValueCodec codec;
    private final ObjectMapper objectMapper;
    private final StatusFieldSupport statusFieldSupport;

    @Transactional(readOnly = true)
    public Responses.TaskListResponse listTasks(Long projectId, Long viewId) {
        projectService.getById(projectId);
        List<Task> tasks;
        if (viewId == null) {
            tasks = taskMapper.selectList(new QueryWrapper<Task>()
                    .eq("project_id", projectId).orderByAsc("sort", "id"));
        } else {
            View view = viewMapper.selectById(viewId);
            if (view == null || !view.getProjectId().equals(projectId)) {
                throw BizException.notFound("视图不存在");
            }
            TaskQuery query = buildQuery(projectId, view.getConfigJson());
            if (query.isMatchSubtasks()) {
                // 有过滤条件：命中的可能是任意层级任务，补回祖先链与命中任务的子孙
                List<Task> matched = taskMapper.selectByViewQuery(query);
                tasks = appendFilterRelatives(matched, projectId);
            } else {
                tasks = taskMapper.selectByViewQuery(query);
                // 无过滤条件只返回顶层任务，补回它们的全部子孙，
                // 保证前端拿到的子任务完整、始终跟随父任务
                tasks = appendDescendants(tasks);
            }
        }
        List<Responses.TaskRowVO> rows = buildRows(projectId, tasks);
        return new Responses.TaskListResponse(rows);
    }

    @Transactional
    public Responses.TaskRowVO createTask(Long projectId, Requests.TaskCreateRequest request) {
        projectService.getById(projectId);
        if (request.parentId() != null) {
            Task parent = taskMapper.selectById(request.parentId());
            if (parent == null || !parent.getProjectId().equals(projectId)) {
                throw BizException.badRequest("父任务不存在或不属于该项目");
            }
        }
        Task task = new Task();
        task.setProjectId(projectId);
        task.setParentId(request.parentId());
        task.setTitle(request.title());
        task.setSort(resolveNewSort(projectId, request.afterTaskId()));
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
        // 新建任务（含收件箱转任务）默认状态为项目配置的待办选项，保证看板/分组直接落在待办列
        initTodoStatus(task);
        return buildRows(projectId, List.of(task)).get(0);
    }

    @Transactional
    public Task updateTask(Long id, Requests.TaskUpdateRequest request) {
        Task task = mustGetTask(id);
        task.setTitle(request.title());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        return task;
    }

    /**
     * 更新任务字段值。
     * 当目标字段是内置 status 字段时，顺带维护完成时间 done_at（与重复规则无关）：
     * 本次值变为项目配置的“完成(role=done)”选项时写入当前时间（Asia/Shanghai），离开则显式清空。
     * 当本次值变为完成选项、旧值不是，且任务带有重复规则时，
     * 在同一事务内派生下一期重复任务，新任务 ID 随响应返回（spawnedTaskId）。
     */
    @Transactional
    public Responses.FieldValuePatchResponse patchField(Long taskId, Long fieldId, Object value) {
        Task task = mustGetTask(taskId);
        Field field = mustGetField(fieldId, task.getProjectId());

        // 更新前先读旧值行，供“是否从非完成态变为完成态”的判断
        TaskFieldValue oldRow = valueMapper.selectOne(new QueryWrapper<TaskFieldValue>()
                .eq("task_id", task.getId()).eq("field_id", field.getId()));
        String oldOptionIds = oldRow == null ? null : oldRow.getValueOptionIds();

        Object normalized;
        if (isTitleField(field)) {
            if (codec.isEmpty(value)) {
                throw BizException.badRequest("任务标题不能为空");
            }
            normalized = saveFieldValue(task, field, value);
            task.setTitle(normalized.toString());
            task.setUpdatedAt(LocalDateTime.now());
            taskMapper.updateById(task);
        } else {
            normalized = saveFieldValue(task, field, value);
        }

        Long spawnedTaskId = null;
        if (isStatusField(field)) {
            String doneOptionId = statusFieldSupport.optionIdByRole(field, StatusFieldSupport.ROLE_DONE);
            boolean wasDone = doneOptionId != null && doneOptionId.equals(oldOptionIds);
            boolean nowDone = doneOptionId != null && doneOptionId.equals(normalized);
            if (wasDone != nowDone) {
                // done_at 供复盘模块按天统计完成口径：任何任务进入完成态都写入，离开完成态显式清空；
                // 清空时 updateById 会忽略 null 字段，必须用 UpdateWrapper.set 显式置 NULL
                LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
                taskMapper.update(null, new UpdateWrapper<Task>()
                        .eq("id", task.getId())
                        .set("done_at", nowDone ? now : null));
                task.setDoneAt(nowDone ? now : null);
            }
            if (nowDone && !wasDone
                    && task.getRepeatRule() != null && !task.getRepeatRule().isBlank()) {
                spawnedTaskId = spawnNextOccurrence(task);
            }
        }
        return new Responses.FieldValuePatchResponse(String.valueOf(fieldId), normalized, spawnedTaskId);
    }

    /**
     * 设置/清除任务重复规则（POST /api/tasks/{id}/repeat）。
     * rule 取 daily/weekly/monthly 之一；null 或空白表示清除重复。
     */
    @Transactional
    public void setRepeatRule(Long id, Requests.RepeatRuleRequest request) {
        mustGetTask(id);
        String rule = request == null || request.rule() == null || request.rule().isBlank()
                ? null : request.rule().trim();
        if (rule != null && !"daily".equals(rule) && !"weekly".equals(rule) && !"monthly".equals(rule)) {
            throw BizException.badRequest("重复规则只支持 daily/weekly/monthly");
        }
        // repeatRule 可能需要置空，而 updateById 默认忽略 null 字段，这里用 UpdateWrapper 显式 set
        taskMapper.update(null, new UpdateWrapper<Task>()
                .eq("id", id)
                .set("repeat_rule", rule)
                .set("updated_at", LocalDateTime.now()));
    }

    @Transactional
    public void move(Requests.MoveTaskRequest request) {
        Task task = mustGetTask(request.taskId());
        if (!task.getProjectId().equals(request.projectId())) {
            throw BizException.badRequest("任务不属于该项目");
        }

        BigDecimal target = resolveMoveSort(request.projectId(), request.afterTaskId());
        task.setSort(target);
        task.setUpdatedAt(LocalDateTime.now());

        if (request.groupFieldId() != null && !codec.isEmpty(request.groupValue())) {
            Field groupField = mustGetField(request.groupFieldId(), request.projectId());
            saveFieldValue(task, groupField, request.groupValue());
        }
        taskMapper.updateById(task);

        if (target.stripTrailingZeros().scale() > 12) {
            rebalance(request.projectId());
        }
    }

    @Transactional
    public void deleteTask(Long id) {
        mustGetTask(id);
        // 逻辑删除整棵子树：子孙任务的字段值/内容等不在此清理，任务行恢复后仍可关联
        List<Long> ids = collectSubtreeIds(id);
        taskMapper.deleteBatchIds(ids);
    }

    /**
     * 为新建任务写入内置 status 字段的默认值（项目配置的 role=todo 选项）。
     * 直接写值表，不再回查任务，避免无意义的二次 update。
     */
    private void initTodoStatus(Task task) {
        Field statusField = fieldMapper.selectOne(new QueryWrapper<Field>()
                .eq("project_id", task.getProjectId())
                .eq("is_builtin", 1).eq("name", "status"));
        if (statusField == null) {
            return;
        }
        String todoOptionId = statusFieldSupport.optionIdByRole(statusField, StatusFieldSupport.ROLE_TODO);
        if (todoOptionId == null) {
            return;
        }
        TaskFieldValue row = new TaskFieldValue();
        row.setTaskId(task.getId());
        row.setFieldId(statusField.getId());
        row.setValueOptionIds(todoOptionId);
        row.setUpdatedAt(LocalDateTime.now());
        valueMapper.insert(row);
    }

    /** 收集任务自身及其全部子孙任务 ID（按 parent_id 逐层展开） */
    private List<Long> collectSubtreeIds(Long rootId) {
        List<Long> all = new ArrayList<>();
        all.add(rootId);
        List<Long> frontier = List.of(rootId);
        while (!frontier.isEmpty()) {
            List<Long> children = taskMapper.selectList(new QueryWrapper<Task>()
                            .in("parent_id", frontier))
                    .stream().map(Task::getId).toList();
            if (children.isEmpty()) {
                break;
            }
            all.addAll(children);
            frontier = children;
        }
        return all;
    }

    /** 在命中的顶层任务列表后追加它们的全部子孙任务（子孙不过滤、不排序，前端按树归位） */
    private List<Task> appendDescendants(List<Task> roots) {
        if (roots.isEmpty()) {
            return roots;
        }
        Map<Long, Task> byId = new LinkedHashMap<>();
        for (Task root : roots) {
            byId.put(root.getId(), root);
        }
        List<Long> frontier = roots.stream().map(Task::getId).toList();
        while (!frontier.isEmpty()) {
            List<Task> children = taskMapper.selectList(new QueryWrapper<Task>()
                    .in("parent_id", frontier).orderByAsc("sort", "id"));
            if (children.isEmpty()) {
                break;
            }
            for (Task child : children) {
                byId.putIfAbsent(child.getId(), child);
            }
            frontier = children.stream().map(Task::getId).toList();
        }
        return new ArrayList<>(byId.values());
    }

    /**
     * 有过滤条件时，matched 是任意层级的命中任务。筛选对所有任务一视同仁：
     * 命中即返回，未命中即排除；另外为每个命中任务补回祖先链，
     * 让命中的子任务能挂在树中展示（祖先仅作为层级上下文，不代表其自身满足条件）。
     * 未命中的子任务不会因为父任务命中而混入，命中的子任务也不会因为父任务未命中而丢失。
     * 结果按项目内 sort/id 稳定排序，前端会再做视图排序/分组。
     */
    private List<Task> appendFilterRelatives(List<Task> matched, Long projectId) {
        if (matched.isEmpty()) {
            return List.of();
        }
        List<Task> all = taskMapper.selectList(new QueryWrapper<Task>()
                .eq("project_id", projectId).orderByAsc("sort", "id"));
        Map<Long, Task> byId = new HashMap<>();
        for (Task t : all) {
            byId.put(t.getId(), t);
        }

        Set<Long> included = new HashSet<>(matched.stream().map(Task::getId).toList());

        // 祖先链：沿 parent_id 上行到顶层（遇到已纳入的节点，其祖先必然也已纳入）
        for (Task m : matched) {
            Long pid = m.getParentId();
            while (pid != null && !included.contains(pid)) {
                Task parent = byId.get(pid);
                if (parent == null) {
                    break;
                }
                included.add(pid);
                pid = parent.getParentId();
            }
        }

        return all.stream().filter(t -> included.contains(t.getId())).toList();
    }

    // ---- 查询构建 ----

    private TaskQuery buildQuery(Long projectId, String configJson) {
        JsonNode root = readConfig(configJson);
        Map<Long, Field> fieldMap = loadFields(projectId);

        TaskQuery query = new TaskQuery();
        query.setProjectId(projectId);
        query.setConjunction("AND");

        Map<Long, String> aliases = new HashMap<>();
        int[] seq = {0};

        JsonNode filters = root.get("filters");
        List<TaskQuery.Cond> conds = new ArrayList<>();
        if (filters != null) {
            String conjunction = filters.path("conjunction").asText("and");
            query.setConjunction("or".equalsIgnoreCase(conjunction) ? "OR" : "AND");
            for (JsonNode node : filters.path("conditions")) {
                conds.add(buildCond(node, fieldMap, aliases, seq));
            }
        }
        query.setConds(conds);
        // 存在过滤条件时子任务同样参与命中；无条件时保持只查顶层、整树补回的旧行为
        query.setMatchSubtasks(!conds.isEmpty());

        List<TaskQuery.SortItem> sorts = new ArrayList<>();
        for (JsonNode node : root.path("sorts")) {
            Field field = resolveNodeField(node.path("fieldId"), fieldMap);
            String alias = aliasFor(field, aliases, seq);
            TaskQuery.SortItem item = new TaskQuery.SortItem();
            item.setAlias(alias);
            item.setColumn(isTitleField(field) ? "title" : FieldSupport.columnOf(field.getType()));
            String dir = node.path("dir").asText("asc").toLowerCase(Locale.ROOT);
            if (!"asc".equals(dir) && !"desc".equals(dir)) {
                throw BizException.badRequest("排序方向只能是 asc/desc");
            }
            item.setDir(dir.toUpperCase(Locale.ROOT));
            sorts.add(item);
        }
        query.setSorts(sorts);

        List<TaskQuery.Join> joins = new ArrayList<>();
        aliases.forEach((fieldId, alias) -> {
            if (!"t".equals(alias)) {
                TaskQuery.Join join = new TaskQuery.Join();
                join.setAlias(alias);
                join.setFieldId(fieldId);
                joins.add(join);
            }
        });
        query.setJoins(joins);
        return query;
    }

    private TaskQuery.Cond buildCond(JsonNode node, Map<Long, Field> fieldMap,
                                     Map<Long, String> aliases, int[] seq) {
        Field field = resolveNodeField(node.path("fieldId"), fieldMap);
        String op = node.path("op").asText("");
        String alias = aliasFor(field, aliases, seq);
        String column = isTitleField(field) ? "title" : FieldSupport.columnOf(field.getType());
        JsonNode valueNode = node.get("value");

        TaskQuery.Cond cond = new TaskQuery.Cond();
        cond.setAlias(alias);
        cond.setColumn(column);

        switch (field.getType()) {
            case "text", "longtext", "member", "checkbox" -> applyTextCond(cond, op, valueNode);
            case "number" -> applyNumberCond(cond, op, valueNode);
            case "select" -> applySelectCond(cond, op, valueNode);
            case "multi_select" -> applyMultiSelectCond(cond, op, valueNode);
            case "date" -> applyDateCond(cond, op, valueNode);
            default -> throw BizException.badRequest("该字段类型不支持筛选");
        }
        if (isTitleField(field) && cond.getExprType().startsWith("OPT")) {
            // title 走主表，表达式类型不变，列已是 t.title
        }
        return cond;
    }

    private void applyTextCond(TaskQuery.Cond cond, String op, JsonNode value) {
        switch (op) {
            case "eq" -> cond.setExprType("STR_EQ");
            case "ne" -> cond.setExprType("STR_NE");
            case "contains" -> cond.setExprType("STR_CONTAINS");
            case "notContains" -> cond.setExprType("STR_NOT_CONTAINS");
            case "isEmpty" -> cond.setExprType("STR_EMPTY");
            case "in", "notIn" -> {
                cond.setExprType("in".equals(op) ? "IN" : "NOT_IN");
                cond.setValues(textList(value));
            }
            default -> throw BizException.badRequest("文本字段不支持算子: " + op);
        }
        if (!"isEmpty".equals(op) && !"in".equals(op) && !"notIn".equals(op)) {
            cond.setValue(value == null ? null : value.asText());
        }
    }

    private void applyNumberCond(TaskQuery.Cond cond, String op, JsonNode value) {
        switch (op) {
            case "eq" -> cond.setExprType("NUM_EQ");
            case "gt" -> cond.setExprType("NUM_GT");
            case "lt" -> cond.setExprType("NUM_LT");
            case "isEmpty" -> {
                cond.setExprType("NUM_EMPTY");
                return;
            }
            case "in", "notIn" -> {
                cond.setExprType("in".equals(op) ? "IN" : "NOT_IN");
                cond.setValues(textList(value));
                return;
            }
            default -> throw BizException.badRequest("数字字段不支持算子: " + op);
        }
        cond.setValue(value == null ? null : value.asText());
    }

    private void applySelectCond(TaskQuery.Cond cond, String op, JsonNode value) {
        switch (op) {
            case "eq" -> cond.setExprType("OPT_EQ");
            case "ne" -> cond.setExprType("OPT_NE");
            case "isEmpty" -> {
                cond.setExprType("OPT_EMPTY");
                return;
            }
            case "in", "notIn" -> {
                cond.setExprType("in".equals(op) ? "IN" : "NOT_IN");
                cond.setValues(textList(value));
                return;
            }
            default -> throw BizException.badRequest("单选字段不支持算子: " + op);
        }
        cond.setValue(value == null ? null : value.asText());
    }

    private void applyMultiSelectCond(TaskQuery.Cond cond, String op, JsonNode value) {
        switch (op) {
            case "eq", "contains" -> {
                cond.setExprType("MULTI_HAS");
                cond.setValue(value == null ? null : value.asText());
            }
            case "isEmpty" -> cond.setExprType("MULTI_EMPTY");
            case "in" -> {
                cond.setExprType("MULTI_HAS_ANY");
                cond.setValues(textList(value));
            }
            default -> throw BizException.badRequest("多选字段不支持算子: " + op);
        }
    }

    private void applyDateCond(TaskQuery.Cond cond, String op, JsonNode value) {
        switch (op) {
            case "eq" -> {
                cond.setExprType("DATE_EQ");
                cond.setValue(codec.parseDateTime(value.asText()));
            }
            case "gt" -> {
                cond.setExprType("DATE_GT");
                cond.setValue(codec.parseDateTime(value.asText()));
            }
            case "lt" -> {
                cond.setExprType("DATE_LT");
                cond.setValue(codec.parseDateTime(value.asText()));
            }
            case "isEmpty" -> cond.setExprType("DATE_EMPTY");
            case "dateBetween" -> {
                List<String> range = textList(value);
                if (range.size() != 2) {
                    throw BizException.badRequest("dateBetween 需要 [开始, 结束]");
                }
                cond.setExprType("DATE_BETWEEN");
                cond.setValue(LocalDate.parse(range.get(0)).atStartOfDay());
                cond.setValue2(LocalDate.parse(range.get(1)).atTime(23, 59, 59));
            }
            case "dateWithin" -> {
                String range = value.asText("");
                LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
                LocalDate start;
                LocalDate end;
                switch (range) {
                    case "today" -> {
                        start = today;
                        end = today;
                    }
                    case "thisWeek" -> {
                        WeekFields weekFields = WeekFields.ISO;
                        start = today.with(weekFields.dayOfWeek(), 1);
                        end = start.plusDays(6);
                    }
                    case "thisMonth" -> {
                        start = today.with(TemporalAdjusters.firstDayOfMonth());
                        end = today.with(TemporalAdjusters.lastDayOfMonth());
                    }
                    default -> throw BizException.badRequest("不支持的 dateWithin 范围: " + range);
                }
                cond.setExprType("DATE_BETWEEN");
                cond.setValue(start.atStartOfDay());
                cond.setValue2(end.atTime(23, 59, 59));
            }
            default -> throw BizException.badRequest("日期字段不支持算子: " + op);
        }
    }

    // ---- 行组装 ----

    private List<Responses.TaskRowVO> buildRows(Long projectId, List<Task> tasks) {
        Map<Long, Field> fields = loadFields(projectId);
        if (tasks.isEmpty()) {
            return List.of();
        }
        List<Long> taskIds = tasks.stream().map(Task::getId).toList();
        Map<Long, List<TaskFieldValue>> valuesByTask = new HashMap<>();
        valueMapper.selectList(new QueryWrapper<TaskFieldValue>().in("task_id", taskIds))
                .forEach(v -> valuesByTask.computeIfAbsent(v.getTaskId(), k -> new ArrayList<>()).add(v));
        Set<Long> tasksWithContent = new HashSet<>(contentMapper.selectList(
                new QueryWrapper<TaskContent>().in("task_id", taskIds)
                        .isNotNull("markdown"))
                .stream()
                .filter(c -> c.getMarkdown() != null && !c.getMarkdown().isBlank())
                .map(TaskContent::getTaskId)
                .toList());

        List<Responses.TaskRowVO> rows = new ArrayList<>();
        for (Task task : tasks) {
            Map<Long, TaskFieldValue> valueByField = new HashMap<>();
            for (TaskFieldValue v : valuesByTask.getOrDefault(task.getId(), List.of())) {
                valueByField.put(v.getFieldId(), v);
            }
            Map<String, Object> values = new LinkedHashMap<>();
            for (Field field : fields.values()) {
                if (isTitleField(field)) {
                    values.put(String.valueOf(field.getId()), task.getTitle());
                } else {
                    values.put(String.valueOf(field.getId()),
                            codec.normalize(field, valueByField.get(field.getId())));
                }
            }
            rows.add(Responses.TaskRowVO.of(task, tasksWithContent.contains(task.getId()), values));
        }
        return rows;
    }

    // ---- 排序 ----

    private BigDecimal resolveNewSort(Long projectId, Long afterTaskId) {
        if (afterTaskId == null) {
            BigDecimal max = maxSort(projectId);
            return max == null ? new BigDecimal(1024) : max.add(new BigDecimal(1024));
        }
        return resolveMoveSort(projectId, afterTaskId);
    }

    private BigDecimal resolveMoveSort(Long projectId, Long afterTaskId) {
        if (afterTaskId == null) {
            BigDecimal min = minSort(projectId);
            return min == null ? new BigDecimal(1024) : min.subtract(new BigDecimal(1024));
        }
        Task after = taskMapper.selectById(afterTaskId);
        if (after == null || !after.getProjectId().equals(projectId)) {
            throw BizException.badRequest("afterTaskId 指向的任务不存在");
        }
        Task next = taskMapper.selectOne(new QueryWrapper<Task>()
                .eq("project_id", projectId)
                .gt("sort", after.getSort())
                .orderByAsc("sort").last("LIMIT 1"));
        if (next == null) {
            return after.getSort().add(new BigDecimal(1024));
        }
        return after.getSort().add(next.getSort()).divide(new BigDecimal(2), 16, RoundingMode.HALF_UP);
    }

    private void rebalance(Long projectId) {
        List<Task> tasks = taskMapper.selectList(new QueryWrapper<Task>()
                .eq("project_id", projectId).orderByAsc("sort", "id"));
        BigDecimal gap = new BigDecimal(1024);
        for (int i = 0; i < tasks.size(); i++) {
            Task task = tasks.get(i);
            task.setSort(gap.multiply(BigDecimal.valueOf(i + 1L)));
            taskMapper.updateById(task);
        }
    }

    private BigDecimal maxSort(Long projectId) {
        Task last = taskMapper.selectOne(new QueryWrapper<Task>()
                .eq("project_id", projectId).orderByDesc("sort", "id").last("LIMIT 1"));
        return last == null ? null : last.getSort();
    }

    private BigDecimal minSort(Long projectId) {
        Task first = taskMapper.selectOne(new QueryWrapper<Task>()
                .eq("project_id", projectId).orderByAsc("sort", "id").last("LIMIT 1"));
        return first == null ? null : first.getSort();
    }

    // ---- 通用辅助 ----

    private Object saveFieldValue(Task task, Field field, Object value) {
        TaskFieldValue existing = valueMapper.selectOne(new QueryWrapper<TaskFieldValue>()
                .eq("task_id", task.getId()).eq("field_id", field.getId()));

        if (codec.isEmpty(value)) {
            if (existing != null) {
                valueMapper.deleteById(existing.getId());
            }
        } else {
            TaskFieldValue row = existing == null ? new TaskFieldValue() : existing;
            row.setTaskId(task.getId());
            row.setFieldId(field.getId());
            codec.apply(row, field, value);
            row.setUpdatedAt(LocalDateTime.now());
            if (existing == null) {
                valueMapper.insert(row);
            } else {
                valueMapper.updateById(row);
            }
        }
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);

        if (codec.isEmpty(value)) {
            return null;
        }
        TaskFieldValue saved = valueMapper.selectOne(new QueryWrapper<TaskFieldValue>()
                .eq("task_id", task.getId()).eq("field_id", field.getId()));
        return codec.normalize(field, saved);
    }

    /**
     * 完成重复任务时派生下一期：新任务与源任务同项目/标题/重复规则，sort 取源任务之后的中点；
     * 复制源任务全部字段值，其中 status 行重置为待办 o1、due_date 行按规则顺延
     * （源任务没有截止日期则从今天起算），其余行原样复制。
     *
     * @return 新任务 ID
     */
    private Long spawnNextOccurrence(Task source) {
        String rule = source.getRepeatRule();
        Map<String, Long> builtinFieldIds = new HashMap<>();
        fieldMapper.selectList(new QueryWrapper<Field>()
                        .eq("project_id", source.getProjectId())
                        .eq("is_builtin", 1)
                        .in("name", List.of("status", "due_date")))
                .forEach(f -> builtinFieldIds.put(f.getName(), f.getId()));

        Task next = new Task();
        next.setProjectId(source.getProjectId());
        next.setParentId(source.getParentId());
        next.setTitle(source.getTitle());
        next.setRepeatRule(rule);
        // 新一期是未完成的新任务，显式置空完成时间
        next.setDoneAt(null);
        next.setSort(resolveMoveSort(source.getProjectId(), source.getId()));
        next.setCreatedAt(LocalDateTime.now());
        next.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(next);

        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        boolean hasDueDateRow = false;
        List<TaskFieldValue> copies = new ArrayList<>();
        for (TaskFieldValue row : valueMapper.selectList(new QueryWrapper<TaskFieldValue>()
                .eq("task_id", source.getId()))) {
            TaskFieldValue copy = new TaskFieldValue();
            copy.setTaskId(next.getId());
            copy.setFieldId(row.getFieldId());
            copy.setUpdatedAt(LocalDateTime.now());
            if (row.getFieldId().equals(builtinFieldIds.get("status"))) {
                // 新一期状态重置为项目配置的待办选项
                Field statusField = fieldMapper.selectById(builtinFieldIds.get("status"));
                copy.setValueOptionIds(statusField == null
                        ? null
                        : statusFieldSupport.optionIdByRole(statusField, StatusFieldSupport.ROLE_TODO));
            } else if (row.getFieldId().equals(builtinFieldIds.get("due_date"))) {
                // 截止日期按规则顺延；源任务没有截止日期则从今天起算
                hasDueDateRow = true;
                LocalDate base = row.getValueDate() == null ? today : row.getValueDate().toLocalDate();
                copy.setValueDate(advance(base, rule).atStartOfDay());
            } else {
                copy.setValueText(row.getValueText());
                copy.setValueNumber(row.getValueNumber());
                copy.setValueOptionIds(row.getValueOptionIds());
                copy.setValueDate(row.getValueDate());
            }
            copies.add(copy);
        }
        if (builtinFieldIds.get("due_date") != null && !hasDueDateRow) {
            TaskFieldValue due = new TaskFieldValue();
            due.setTaskId(next.getId());
            due.setFieldId(builtinFieldIds.get("due_date"));
            due.setValueDate(advance(today, rule).atStartOfDay());
            due.setUpdatedAt(LocalDateTime.now());
            copies.add(due);
        }
        for (TaskFieldValue copy : copies) {
            valueMapper.insert(copy);
        }
        return next.getId();
    }

    /** 重复周期推进：daily=+1 天、weekly=+7 天、monthly=+1 个月（LocalDate 语义，月尾自动钳制） */
    private LocalDate advance(LocalDate date, String rule) {
        return switch (rule) {
            case "daily" -> date.plusDays(1);
            case "weekly" -> date.plusDays(7);
            case "monthly" -> date.plusMonths(1);
            default -> date;
        };
    }

    /** 内置 status 字段：is_builtin=1 且 name=status */
    private boolean isStatusField(Field field) {
        return statusFieldSupport.isStatusField(field);
    }

    private Task mustGetTask(Long id) {
        Task task = taskMapper.selectById(id);
        if (task == null) {
            throw BizException.notFound("任务不存在");
        }
        return task;
    }

    private Map<Long, Field> loadFields(Long projectId) {
        Map<Long, Field> map = new LinkedHashMap<>();
        fieldMapper.selectList(new QueryWrapper<Field>()
                        .eq("project_id", projectId).orderByAsc("sort", "id"))
                .forEach(f -> map.put(f.getId(), f));
        return map;
    }

    private Field mustGetField(Long fieldId, Long projectId) {
        Field field = fieldMapper.selectById(fieldId);
        if (field == null || !field.getProjectId().equals(projectId)) {
            throw BizException.badRequest("字段不存在或不属于该项目");
        }
        return field;
    }

    private Field resolveNodeField(JsonNode fieldIdNode, Map<Long, Field> fieldMap) {
        if (fieldIdNode == null || fieldIdNode.isNull()) {
            throw BizException.badRequest("条件缺少 fieldId");
        }
        try {
            Long fieldId = Long.valueOf(fieldIdNode.asText());
            Field field = fieldMap.get(fieldId);
            if (field == null) {
                throw BizException.badRequest("字段不存在: " + fieldId);
            }
            return field;
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("fieldId 非法");
        }
    }

    private String aliasFor(Field field, Map<Long, String> aliases, int[] seq) {
        if (isTitleField(field)) {
            aliases.putIfAbsent(field.getId(), "t");
            return "t";
        }
        return aliases.computeIfAbsent(field.getId(), k -> "fv" + (seq[0]++));
    }

    private boolean isTitleField(Field field) {
        return field.getIsBuiltin() == 1 && "title".equals(field.getName());
    }

    private List<String> textList(JsonNode node) {
        if (node == null || !node.isArray()) {
            throw BizException.badRequest("该算子需要数组参数");
        }
        List<String> result = new ArrayList<>();
        node.forEach(n -> result.add(n.asText()));
        return result;
    }

    private JsonNode readConfig(String configJson) {
        try {
            return objectMapper.readTree(configJson == null || configJson.isBlank() ? "{}" : configJson);
        } catch (Exception ex) {
            throw BizException.badRequest("视图配置格式错误");
        }
    }
}
