package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
            tasks = taskMapper.selectByViewQuery(query);
        }
        List<Responses.TaskRowVO> rows = buildRows(projectId, tasks);
        return new Responses.TaskListResponse(rows);
    }

    @Transactional
    public Responses.TaskRowVO createTask(Long projectId, Requests.TaskCreateRequest request) {
        projectService.getById(projectId);
        Task task = new Task();
        task.setProjectId(projectId);
        task.setTitle(request.title());
        task.setSort(resolveNewSort(projectId, request.afterTaskId()));
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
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

    @Transactional
    public Responses.FieldValuePatchResponse patchField(Long taskId, Long fieldId, Object value) {
        Task task = mustGetTask(taskId);
        Field field = mustGetField(fieldId, task.getProjectId());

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
        return new Responses.FieldValuePatchResponse(String.valueOf(fieldId), normalized);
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
        taskMapper.deleteById(id);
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
