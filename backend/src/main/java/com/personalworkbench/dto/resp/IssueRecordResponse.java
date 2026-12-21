package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * @author luyan
 * @classname IssueRecordResponse
 * @description 问题记录响应
 * @since 2026-12-19
 */
public record IssueRecordResponse(Long id, String title, LocalDateTime occurredAt,
                                  String systemName, String environment, String symptom,
                                  String impact, String steps, String rootCause,
                                  String resolution, String reviewAction, String status,
                                  Long taskId, Long projectId, String localRef,
                                  int occurrenceCount, LocalDateTime lastSeenAt,
                                  LocalDateTime createdAt, LocalDateTime updatedAt) {
}
