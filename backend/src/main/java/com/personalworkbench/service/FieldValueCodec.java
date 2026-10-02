package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.entity.Field;
import com.personalworkbench.entity.TaskFieldValue;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 动态字段值：外部归一化值与多列存储之间的转换。
 */
@Component
public class FieldValueCodec {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter OUTPUT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    public boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence cs) {
            return cs.toString().isBlank();
        }
        if (value instanceof Collection<?> c) {
            return c.isEmpty();
        }
        if (value instanceof Map<?, ?> m) {
            return m.isEmpty();
        }
        return false;
    }

    /** 将外部值写入对应物理列，返回需要持久化的对象（不含 id/taskId/fieldId）。 */
    public void apply(TaskFieldValue row, Field field, Object value) {
        if (isEmpty(value)) {
            row.setValueText(null);
            row.setValueNumber(null);
            row.setValueOptionIds(null);
            row.setValueDate(null);
            return;
        }
        switch (field.getType()) {
            case "text", "longtext", "member", "checkbox" -> {
                row.setValueText(value.toString());
                row.setValueNumber(null);
                row.setValueOptionIds(null);
                row.setValueDate(null);
            }
            case "number" -> {
                try {
                    row.setValueNumber(new BigDecimal(value.toString().trim()));
                } catch (NumberFormatException ex) {
                    throw BizException.badRequest("数字格式不正确");
                }
                row.setValueText(null);
                row.setValueOptionIds(null);
                row.setValueDate(null);
            }
            case "select" -> {
                row.setValueOptionIds(value.toString());
                row.setValueText(null);
                row.setValueNumber(null);
                row.setValueDate(null);
            }
            case "multi_select" -> {
                if (!(value instanceof Collection<?> collection)) {
                    throw BizException.badRequest("多选字段值必须是数组");
                }
                List<String> ids = new ArrayList<>();
                for (Object item : collection) {
                    if (item != null && !item.toString().isBlank()) {
                        ids.add(item.toString());
                    }
                }
                row.setValueOptionIds(ids.isEmpty() ? null : String.join(",", ids));
                row.setValueText(null);
                row.setValueNumber(null);
                row.setValueDate(null);
            }
            case "date" -> {
                row.setValueDate(parseDateTime(value.toString()));
                row.setValueText(null);
                row.setValueNumber(null);
                row.setValueOptionIds(null);
            }
            default -> throw BizException.badRequest("不支持的字段类型: " + field.getType());
        }
    }

    /** 存储值 → 对外归一化值。 */
    public Object normalize(Field field, TaskFieldValue row) {
        if (row == null) {
            return null;
        }
        return switch (field.getType()) {
            case "text", "longtext", "member", "checkbox" -> row.getValueText();
            case "number" -> row.getValueNumber();
            case "select" -> row.getValueOptionIds();
            case "multi_select" -> {
                if (row.getValueOptionIds() == null || row.getValueOptionIds().isBlank()) {
                    yield null;
                }
                yield List.of(row.getValueOptionIds().split(","));
            }
            case "date" -> row.getValueDate() == null ? null
                    : row.getValueDate().atZone(ZONE).format(OUTPUT_DATE);
            default -> null;
        };
    }

    public LocalDateTime parseDateTime(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() <= 10) {
            return LocalDate.parse(trimmed).atStartOfDay();
        }
        try {
            return OffsetDateTime.parse(trimmed).atZoneSameInstant(ZONE).toLocalDateTime();
        } catch (Exception ignored) {
            try {
                return LocalDateTime.parse(trimmed);
            } catch (Exception ex) {
                throw BizException.badRequest("日期格式不正确: " + trimmed);
            }
        }
    }
}
