package com.personalworkbench.dto.resp;

/**
 * record_issue 结果：标明是否新建（幂等重试为 false）。
 */
public record AiRecordIssueResponse(IssueDetailResponse issue, boolean created) {
}