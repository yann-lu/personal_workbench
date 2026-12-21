package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * AI record_issue：要求幂等键，其余字段与问题记录一致。
 */
public record AiIssueRecordRequest(
        @NotBlank @Size(max = 64) String idempotencyKey,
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
        String localRef,
        String timelineNote) {
}