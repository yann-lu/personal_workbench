package com.personalworkbench.dto.req;

import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * AI update_issue：仅提交需要变更的字段；时间线通过 timelineNote / appendSteps 追加。
 */
public record AiIssueUpdateRequest(
        @Size(max = 128) String title,
        LocalDateTime occurredAt,
        @Size(max = 128) String systemName,
        @Size(max = 64) String environment,
        String symptom,
        String impact,
        String appendSteps,
        String rootCause,
        String resolution,
        String reviewAction,
        String status,
        Long taskId,
        String localRef,
        String timelineNote,
        Boolean recordOccurrence) {
}