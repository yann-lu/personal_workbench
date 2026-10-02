package com.personalworkbench.service;

import com.personalworkbench.common.BizException;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 字段类型 → 物理列 白名单映射。列名只能从这里产生，禁止外部传入列名。
 */
public final class FieldSupport {

    public static final Set<String> FIELD_TYPES = Set.of(
            "text", "longtext", "number", "select", "multi_select", "date", "member", "checkbox");

    private static final Map<String, List<String>> COLUMN_BY_TYPE = Map.of(
            "text", List.of("value_text"),
            "longtext", List.of("value_text"),
            "member", List.of("value_text"),
            "number", List.of("value_number"),
            "select", List.of("value_option_ids"),
            "multi_select", List.of("value_option_ids"),
            "date", List.of("value_date"));

    private FieldSupport() {
    }

    public static String columnOf(String type) {
        List<String> column = COLUMN_BY_TYPE.get(type);
        if (column == null) {
            throw BizException.badRequest("不支持的字段类型: " + type);
        }
        return column.get(0);
    }
}
