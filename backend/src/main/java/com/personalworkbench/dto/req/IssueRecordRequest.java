package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * @author luyan
 * @classname IssueRecordRequest
 * @description 问题记录的创建与更新参数
 * @since 2026-12-19
 */
public record IssueRecordRequest(
        @NotBlank @Size(max = 128) String title,
        LocalDateTime occurredAt,
        @Size(max = 128) String systemName,
        @Size(max = 64) String environment,
        String symptom,
        String impact,
        String steps,
        String rootCause,
        String resolution,
        String reviewAction,
        String status,
        Long taskId,
        String localRef) {
}
