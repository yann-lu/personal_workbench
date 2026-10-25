package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.View;
import com.personalworkbench.mapper.ProjectMapper;
import com.personalworkbench.mapper.ViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ViewService {

    private final ViewMapper viewMapper;
    private final ProjectMapper projectMapper;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<Responses.ViewVO> list(Long projectId) {
        if (projectMapper.selectById(projectId) == null) {
            throw BizException.notFound("项目不存在");
        }
        return viewMapper.selectList(new QueryWrapper<View>()
                        .eq("project_id", projectId).orderByAsc("sort", "id"))
                .stream().map(this::toVO).toList();
    }

    private Responses.ViewVO toVO(View view) {
        return new Responses.ViewVO(view.getId(), view.getProjectId(), view.getName(), view.getType(),
                view.getConfigJson() == null ? "null" : view.getConfigJson(),
                view.getSort(), view.getCreatedAt());
    }

    @Transactional
    public Responses.ViewVO create(Long projectId, Requests.ViewCreateRequest request) {
        if (projectMapper.selectById(projectId) == null) {
            throw BizException.notFound("项目不存在");
        }
        String type = request.type();
        if (!"table".equals(type) && !"board".equals(type) && !"calendar".equals(type)) {
            throw BizException.badRequest("视图类型只能是 table/board/calendar");
        }
        View view = new View();
        view.setProjectId(projectId);
        view.setName(request.name());
        view.setType(type);
        view.setConfigJson(writeConfig(request.config()));
        view.setSort(nextSort(projectId));
        view.setCreatedAt(LocalDateTime.now());
        viewMapper.insert(view);
        return toVO(view);
    }

    @Transactional
    public Responses.ViewVO update(Long id, Requests.ViewUpdateRequest request) {
        View view = mustGet(id);
        if (request.name() != null) {
            view.setName(request.name());
        }
        if (request.config() != null) {
            view.setConfigJson(writeConfig(request.config()));
        }
        viewMapper.updateById(view);
        return toVO(view);
    }

    @Transactional
    public void delete(Long id) {
        mustGet(id);
        viewMapper.deleteById(id);
    }

    private View mustGet(Long id) {
        View view = viewMapper.selectById(id);
        if (view == null) {
            throw BizException.notFound("视图不存在");
        }
        return view;
    }

    private Integer nextSort(Long projectId) {
        View last = viewMapper.selectOne(new QueryWrapper<View>()
                .eq("project_id", projectId).orderByDesc("sort", "id").last("LIMIT 1"));
        return (last == null ? 0 : last.getSort()) + 1;
    }

    private String writeConfig(Object config) {
        if (config == null) {
            return null;
        }
        try {
            JsonNode node = objectMapper.valueToTree(config);
            return objectMapper.writeValueAsString(node);
        } catch (Exception ex) {
            throw BizException.badRequest("视图配置格式错误");
        }
    }
}
