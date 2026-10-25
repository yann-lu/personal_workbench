package com.personalworkbench.dto;

import lombok.Data;

import java.util.List;

/**
 * 任务查询模型。alias/column/exprType/dir 全部由服务端按白名单生成，
 * 不接受用户传入的列名，供 MyBatis 动态 SQL 使用。
 */
@Data
public class TaskQuery {

    private Long projectId;

    private String conjunction;

    /**
     * 过滤条件是否同时作用于子任务。
     * true 时查询不限制 parent_id，命中任意层级任务；false 时仅查询顶层任务（无过滤条件的旧行为）。
     */
    private boolean matchSubtasks;

    private List<Join> joins;

    private List<Cond> conds;

    private List<SortItem> sorts;

    @Data
    public static class Join {
        private String alias;
        private Long fieldId;
    }

    @Data
    public static class Cond {
        private String alias;
        private String column;
        private String exprType;
        private Object value;
        private Object value2;
        private List<String> values;
    }

    @Data
    public static class SortItem {
        private String alias;
        private String column;
        private String dir;
    }
}
