package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.entity.Field;
import com.personalworkbench.mapper.FieldMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RequirementStatusSupport {
    private final FieldMapper fieldMapper;
    private final ObjectMapper objectMapper;

    public String resolveStatusName(Long projectId, String optionId) {
        if (optionId == null || optionId.isBlank()) {
            return null;
        }
        Field statusField = fieldMapper.selectOne(new QueryWrapper<Field>()
                .eq("project_id", projectId).eq("is_builtin", 1).eq("name", "status"));
        if (statusField == null || statusField.getOptionsJson() == null) {
            return optionId;
        }
        try {
            for (JsonNode option : objectMapper.readTree(statusField.getOptionsJson())) {
                if (optionId.equals(option.path("id").asText(null))) {
                    return option.path("name").asText(optionId);
                }
            }
        } catch (Exception ignored) {
            return optionId;
        }
        return optionId;
    }
}