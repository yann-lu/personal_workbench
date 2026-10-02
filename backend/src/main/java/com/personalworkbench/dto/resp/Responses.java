package com.personalworkbench.dto.resp;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Responses {

    private Responses() {
    }

    @Data
    @AllArgsConstructor
    public static class UserVO {
        private Long id;
        private String username;
        private String nickname;
    }

    @Data
    @AllArgsConstructor
    public static class LoginResponse {
        private String token;
        private UserVO user;
    }

    @Data
    @AllArgsConstructor
    public static class FieldVO {
        private Long id;
        private Long projectId;
        private String name;
        private String type;
        @com.fasterxml.jackson.annotation.JsonRawValue
        private String optionsJson;
        private Integer isBuiltin;
        private Integer width;
        private Integer sort;
        private Integer hiddenDefault;
    }

        @Data
        @AllArgsConstructor
        public static class ViewVO {
            private Long id;
            private Long projectId;
            private String name;
            private String type;
            @com.fasterxml.jackson.annotation.JsonRawValue
            private String configJson;
            private Integer sort;
            private java.time.LocalDateTime createdAt;
        }

    @Data
    @AllArgsConstructor
    public static class TaskRowVO {
        private Long id;
        private Long projectId;
        private String title;
        private BigDecimal sort;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private Boolean hasContent;
        private Map<String, Object> values;

        public static TaskRowVO of(com.personalworkbench.entity.Task task, boolean hasContent,
                                   Map<String, Object> values) {
            return new TaskRowVO(task.getId(), task.getProjectId(), task.getTitle(), task.getSort(),
                    task.getCreatedAt(), task.getUpdatedAt(), hasContent, new LinkedHashMap<>(values));
        }
    }

    @Data
    @AllArgsConstructor
    public static class TaskListResponse {
        private List<TaskRowVO> tasks;
    }

    @Data
    @AllArgsConstructor
    public static class FieldValuePatchResponse {
        private String fieldId;
        private Object value;
    }

    @Data
    @AllArgsConstructor
    public static class ContentVO {
        private String markdown;
        private Integer version;
        private LocalDateTime updatedAt;
    }

    @Data
    @AllArgsConstructor
    public static class FileUploadVO {
        private String url;
        private String name;
        private Integer width;
        private Integer height;
        private Long size;
        private String mime;
    }
}
