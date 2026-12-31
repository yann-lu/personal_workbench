package com.personalworkbench.dto.req;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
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
            Long afterTaskId,
            Long parentId) {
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

    /**
     * 收件箱新建捕获物请求
     *
     * @param title 捕获物标题，不能为空
     */
    public record InboxCreateRequest(
            @NotBlank String title) {
    }

    /**
     * 收件箱捕获物重命名请求
     *
     * @param title 新标题，不能为空
     */
    public record InboxRenameRequest(
            @NotBlank String title) {
    }

    /**
     * 收件箱捕获物转任务请求
     *
     * @param projectId 目标项目 ID，必须存在且未归档
     */
    public record InboxConvertRequest(
            @NotNull Long projectId) {
    }

    /**
     * 今日独立任务新建/编辑请求。标题必填；未提供日期时新建默认今天，
     * 编辑时显式传入 null 表示放回未定日期的收件箱。
     */
    public record StandaloneTaskRequest(
            @NotBlank String title,
            String scheduledDate,
            String category) {
    }

    /** 今日独立任务关联到已有项目的请求 */
    public record StandaloneConvertRequest(
            @NotNull Long projectId) {
    }

    /**
     * 任务重复规则设置请求
     *
     * @param rule 重复规则：daily=每天、weekly=每周、monthly=每月；null 或空白=清除重复
     */
    public record RepeatRuleRequest(String rule) {
    }

    /**
     * 能力库条目新建/更新请求（新建与全量更新共用）
     *
     * @param type           类型：mcp / skill / function
     * @param name           名称，trim 后不能为空
     * @param summary        一句话用途
     * @param description    Markdown 使用笔记
     * @param sourceUrl      来源链接
     * @param installCommand 安装命令/配置片段（仅展示，不执行）
     * @param content        可安装产物
     * @param meta           类型专属字段
     * @param tags           标签列表
     * @param status         inbox / trying / using / archived，缺省 inbox
     * @param favorite       是否收藏
     * @param sourcePath     本地导入来源路径
     */
    public record CapabilityUpsertRequest(
            @NotBlank String type,
            @NotBlank String name,
            String summary,
            String description,
            String sourceUrl,
            String installCommand,
            String content,
            JsonNode meta,
            List<String> tags,
            String status,
            Boolean favorite,
            String sourcePath) {
    }

    /** 能力库批量导入请求 */
    public record CapabilityImportRequest(
            @Valid @NotNull List<CapabilityUpsertRequest> items) {
    }

    /** 记录一次本地安装（安装动作由桌面壳完成，这里只落最后安装目标） */
    public record CapabilityInstalledRequest(
            @NotBlank String target) {
    }

    /** 能力库批量删除请求 */
    public record CapabilityBatchDeleteRequest(
            @NotNull List<Long> ids) {
    }

}
