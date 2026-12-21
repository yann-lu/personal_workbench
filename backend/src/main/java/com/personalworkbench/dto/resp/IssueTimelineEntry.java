package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * 问题处理时间线条目（追加式）。
 */
public record IssueTimelineEntry(Long id, String kind, String content, LocalDateTime createdAt) {
}