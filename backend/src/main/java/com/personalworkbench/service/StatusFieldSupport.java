package com.personalworkbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.entity.Field;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 内置 status 字段的选项语义支持。
 *
 * <p>状态选项按项目存储在 field.options_json 中，项目可自由新增/改名/删除中间状态；
 * 两个业务语义通过选项上的 role 标记解析，而不是写死选项 ID：
 * <ul>
 *     <li>role=todo：新任务的默认状态（初始与重复任务派生下一期时使用）</li>
 *     <li>role=done：完成状态（维护 done_at、今日视图过滤、完成统计口径）</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class StatusFieldSupport {

    public static final String ROLE_TODO = "todo";
    public static final String ROLE_DONE = "done";

    private final ObjectMapper objectMapper;

    /** 内置 status 字段：is_builtin=1 且 name=status */
    public boolean isStatusField(Field field) {
        return field.getIsBuiltin() != null && field.getIsBuiltin() == 1 && "status".equals(field.getName());
    }

    /** 解析 status 字段中携带指定 role 的选项 ID；不存在返回 null */
    public String optionIdByRole(Field statusField, String role) {
        return statusField == null ? null : optionIdByRole(statusField.getOptionsJson(), role);
    }

    /** 解析 options_json 原文中携带指定 role 的选项 ID；不存在返回 null */
    public String optionIdByRole(String optionsJson, String role) {
        if (optionsJson == null || optionsJson.isBlank() || "null".equals(optionsJson.trim())) {
            return null;
        }
        try {
            for (JsonNode option : objectMapper.readTree(optionsJson)) {
                if (role.equals(option.path("role").asText(null))) {
                    return option.path("id").asText(null);
                }
            }
        } catch (Exception ex) {
            throw BizException.badRequest("状态选项格式错误");
        }
        return null;
    }

    /** 校验内置 status 字段的新选项列表。 */
    public void validateOptions(Field currentField, List<?> options) {
        if (options == null || options.isEmpty()) {
            throw BizException.badRequest("状态选项不能为空");
        }
        List<String> ids = new ArrayList<>();
        boolean hasTodo = false;
        boolean hasDone = false;
        for (Object item : options) {
            JsonNode node = objectMapper.valueToTree(item);
            String id = node.path("id").asText(null);
            String name = node.path("name").asText(null);
            if (id == null || id.isBlank()) {
                throw BizException.badRequest("状态选项缺少 id");
            }
            if (name == null || name.isBlank()) {
                throw BizException.badRequest("状态选项名称不能为空");
            }
            if (ids.contains(id)) {
                throw BizException.badRequest("状态选项 id 重复: " + id);
            }
            ids.add(id);
            String role = node.path("role").asText(null);
            if (ROLE_TODO.equals(role)) {
                hasTodo = true;
            } else if (ROLE_DONE.equals(role)) {
                hasDone = true;
            } else if (role != null && !role.isBlank()) {
                throw BizException.badRequest("状态选项 role 只能是 todo/done: " + role);
            }
        }
        if (!hasTodo || !hasDone) {
            throw BizException.badRequest("状态选项中必须各保留一个“默认（待办）”和“完成”选项");
        }
        // role 承载项不允许更换到别的选项上：避免存量任务的完成态/默认态语义静默漂移
        String currentTodo = optionIdByRole(currentField, ROLE_TODO);
        String currentDone = optionIdByRole(currentField, ROLE_DONE);
        if (currentTodo != null && !currentTodo.equals(optionIdByRole(options, ROLE_TODO))) {
            throw BizException.badRequest("不可更换默认（待办）状态选项");
        }
        if (currentDone != null && !currentDone.equals(optionIdByRole(options, ROLE_DONE))) {
            throw BizException.badRequest("不可更换完成状态选项");
        }
    }

    private String optionIdByRole(List<?> options, String role) {
        for (Object item : options) {
            JsonNode node = objectMapper.valueToTree(item);
            if (role.equals(node.path("role").asText(null))) {
                return node.path("id").asText(null);
            }
        }
        return null;
    }

}

