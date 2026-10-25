package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.entity.Field;
import com.personalworkbench.entity.Project;
import com.personalworkbench.entity.View;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.ProjectMapper;
import com.personalworkbench.mapper.ViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private static final String STATUS_OPTIONS = """
            [{"id":"o1","name":"待办","color":"gray","role":"todo"},{"id":"o2","name":"进行中","color":"blue"},{"id":"o3","name":"已完成","color":"green","role":"done"}]
            """;

    private static final String PRIORITY_OPTIONS = """
            [{"id":"o1","name":"紧急","color":"red"},{"id":"o2","name":"高","color":"orange"},{"id":"o3","name":"中","color":"yellow"},{"id":"o4","name":"低","color":"gray"}]
            """;

    private record BuiltinField(String name, String type, int width, int sort,
                                boolean hiddenDefault, String optionsJson) {
    }

    private static final List<BuiltinField> BUILTIN_FIELDS = List.of(
            new BuiltinField("title", "text", 260, 1, false, null),
            new BuiltinField("status", "select", 140, 2, false, STATUS_OPTIONS),
            new BuiltinField("priority", "select", 140, 3, false, PRIORITY_OPTIONS),
            new BuiltinField("assignee", "member", 120, 4, false, null),
            new BuiltinField("start_date", "date", 150, 5, true, null),
            new BuiltinField("due_date", "date", 150, 6, false, null),
            new BuiltinField("description", "longtext", 200, 7, true, null));

    private final ProjectMapper projectMapper;
    private final FieldMapper fieldMapper;
    private final ViewMapper viewMapper;
    private final ObjectMapper objectMapper;

    public List<Project> list(Boolean archived) {
        QueryWrapper<Project> wrapper = new QueryWrapper<>();
        if (archived != null) {
            wrapper.eq("archived", archived ? 1 : 0);
        }
        wrapper.orderByAsc("sort", "id");
        return projectMapper.selectList(wrapper);
    }

    public Project getById(Long id) {
        Project project = projectMapper.selectById(id);
        if (project == null) {
            throw BizException.notFound("项目不存在");
        }
        return project;
    }

    @Transactional
    public Project create(Requests.ProjectCreateRequest request) {
        Project project = new Project();
        project.setName(request.name());
        project.setIcon(request.icon());
        project.setColor(request.color());
        project.setSort(nextSort());
        project.setArchived(0);
        project.setDeleted(0);
        project.setCreatedAt(LocalDateTime.now());
        project.setUpdatedAt(LocalDateTime.now());
        projectMapper.insert(project);

        Map<String, Long> fieldIds = initBuiltinFields(project.getId());
        initDefaultView(project.getId(), fieldIds);
        return project;
    }

    public Project update(Long id, Requests.ProjectUpdateRequest request) {
        Project project = getById(id);
        project.setName(request.name());
        project.setIcon(request.icon());
        project.setColor(request.color());
        project.setUpdatedAt(LocalDateTime.now());
        projectMapper.updateById(project);
        return project;
    }

    public Project setArchived(Long id, boolean archived) {
        Project project = getById(id);
        project.setArchived(archived ? 1 : 0);
        project.setUpdatedAt(LocalDateTime.now());
        projectMapper.updateById(project);
        return project;
    }

    public void delete(Long id) {
        getById(id);
        projectMapper.deleteById(id);
    }

    private Integer nextSort() {
        Project last = projectMapper.selectOne(new QueryWrapper<Project>()
                .orderByDesc("sort", "id").last("LIMIT 1"));
        return (last == null || last.getSort() == null ? 0 : last.getSort()) + 1024;
    }

    private Map<String, Long> initBuiltinFields(Long projectId) {
        Map<String, Long> fieldIds = new LinkedHashMap<>();
        for (BuiltinField spec : BUILTIN_FIELDS) {
            Field field = new Field();
            field.setProjectId(projectId);
            field.setName(spec.name());
            field.setType(spec.type());
            field.setOptionsJson(spec.optionsJson() == null ? null : spec.optionsJson().trim());
            field.setIsBuiltin(1);
            field.setWidth(spec.width());
            field.setSort(spec.sort());
            field.setHiddenDefault(spec.hiddenDefault() ? 1 : 0);
            fieldMapper.insert(field);
            fieldIds.put(spec.name(), field.getId());
        }
        return fieldIds;
    }

    private void initDefaultView(Long projectId, Map<String, Long> fieldIds) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("groupBy", String.valueOf(fieldIds.get("status")));
        config.put("groupCollapsed", List.of());
        config.put("sorts", List.of());
        config.put("filters", Map.of("conjunction", "and", "conditions", List.of()));
        config.put("visibleFields", List.of());
        config.put("fieldWidths", Map.of());
        config.put("board", Map.of(
                "groupFieldId", String.valueOf(fieldIds.get("status")),
                "cardFields", List.of(
                        String.valueOf(fieldIds.get("priority")),
                        String.valueOf(fieldIds.get("due_date")))));
        config.put("density", "comfortable");

        View view = new View();
        view.setProjectId(projectId);
        view.setName("表格");
        view.setType("table");
        try {
            view.setConfigJson(objectMapper.writeValueAsString(config));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        view.setSort(1);
        view.setCreatedAt(LocalDateTime.now());
        viewMapper.insert(view);
    }
}
