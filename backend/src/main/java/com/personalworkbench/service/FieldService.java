package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Field;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.ProjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FieldService {

    private final FieldMapper fieldMapper;
    private final ProjectMapper projectMapper;
    private final ObjectMapper objectMapper;

    public List<Responses.FieldVO> list(Long projectId) {
        if (projectMapper.selectById(projectId) == null) {
            throw BizException.notFound("项目不存在");
        }
        return fieldMapper.selectList(new QueryWrapper<Field>()
                        .eq("project_id", projectId).orderByAsc("sort", "id"))
                .stream().map(this::toVO).toList();
    }

    public Responses.FieldVO create(Long projectId, Requests.FieldCreateRequest request) {
        if (projectMapper.selectById(projectId) == null) {
            throw BizException.notFound("项目不存在");
        }
        if (!FieldSupport.FIELD_TYPES.contains(request.type())) {
            throw BizException.badRequest("不支持的字段类型: " + request.type());
        }
        Field field = new Field();
        field.setProjectId(projectId);
        field.setName(request.name());
        field.setType(request.type());
        field.setOptionsJson(writeOptions(request.type(), request.options()));
        field.setIsBuiltin(0);
        field.setWidth(request.width() == null ? 160 : request.width());
        field.setSort(nextSort(projectId));
        field.setHiddenDefault(0);
        fieldMapper.insert(field);
        return toVO(field);
    }

    public Responses.FieldVO update(Long id, Requests.FieldUpdateRequest request) {
        Field field = mustGet(id);
        if (request.name() != null) {
            if (field.getIsBuiltin() == 1) {
                throw BizException.badRequest("内置字段不可改名");
            }
            field.setName(request.name());
        }
        if (request.options() != null) {
            field.setOptionsJson(writeOptions(field.getType(), request.options()));
        }
        if (request.width() != null) {
            field.setWidth(request.width());
        }
        fieldMapper.updateById(field);
        return toVO(field);
    }

    public void move(Long id, Long afterFieldId) {
        Field field = mustGet(id);
        if (afterFieldId == null) {
            field.setSort(1);
            fieldMapper.updateById(field);
            return;
        }
        Field after = mustGet(afterFieldId);
        if (!after.getProjectId().equals(field.getProjectId())) {
            throw BizException.badRequest("字段不属于同一项目");
        }
        fieldMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Field>()
                .eq("project_id", field.getProjectId())
                .gt("sort", after.getSort())
                .setSql("sort = sort + 1"));
        field.setSort(after.getSort() + 1);
        fieldMapper.updateById(field);
    }

    public void delete(Long id) {
        Field field = mustGet(id);
        if (field.getIsBuiltin() == 1) {
            throw BizException.badRequest("内置字段不可删除");
        }
        fieldMapper.deleteById(id);
    }

    private Field mustGet(Long id) {
        Field field = fieldMapper.selectById(id);
        if (field == null) {
            throw BizException.notFound("字段不存在");
        }
        return field;
    }

    private Integer nextSort(Long projectId) {
        Field last = fieldMapper.selectOne(new QueryWrapper<Field>()
                .eq("project_id", projectId).orderByDesc("sort", "id").last("LIMIT 1"));
        return (last == null ? 0 : last.getSort()) + 1;
    }

    private String writeOptions(String type, List<Map<String, String>> options) {
        if (!"select".equals(type) && !"multi_select".equals(type)) {
            return null;
        }
        if (options == null || options.isEmpty()) {
            throw BizException.badRequest("选项字段必须提供 options");
        }
        try {
            return objectMapper.writeValueAsString(options);
        } catch (JsonProcessingException ex) {
            throw BizException.badRequest("选项格式错误");
        }
    }

    private Responses.FieldVO toVO(Field field) {
        return new Responses.FieldVO(field.getId(), field.getProjectId(), field.getName(), field.getType(),
                field.getOptionsJson() == null ? "null" : field.getOptionsJson(),
                field.getIsBuiltin(), field.getWidth(), field.getSort(), field.getHiddenDefault());
    }
}
