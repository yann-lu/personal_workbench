package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public final class Requests {

    private Requests() {
    }

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password) {
    }

    public record ProjectCreateRequest(
            @NotBlank String name,
            String icon,
            String color) {
    }

    public record ProjectUpdateRequest(
            @NotBlank String name,
            String icon,
            String color) {
    }

    public record ArchiveRequest(
            @NotNull Boolean archived) {
    }

    public record FieldCreateRequest(
            @NotBlank String name,
            @NotBlank String type,
            List<Map<String, String>> options,
            Integer width) {
    }

    public record FieldUpdateRequest(
            String name,
            List<Map<String, String>> options,
            Integer width) {
    }

    public record FieldMoveRequest(
            Long afterFieldId) {
    }

    public record TaskCreateRequest(
            @NotBlank String title,
            Long afterTaskId) {
    }

    public record TaskUpdateRequest(
            @NotBlank String title) {
    }

    public record MoveTaskRequest(
            @NotNull Long taskId,
            @NotNull Long projectId,
            Long afterTaskId,
            Long groupFieldId,
            Object groupValue) {
    }

    public record FieldValuePatchRequest(
            Object value) {
    }

    public record ContentSaveRequest(
            @NotNull String markdown,
            @NotNull Integer expectedVersion) {
    }

    public record ViewCreateRequest(
            @NotBlank String name,
            @NotBlank String type,
            Object config) {
    }

    public record ViewUpdateRequest(
            String name,
            Object config) {
    }
}
