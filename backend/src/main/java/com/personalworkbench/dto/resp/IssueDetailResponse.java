package com.personalworkbench.dto.resp;

import java.util.List;

/**
 * 含时间线的问题详情，供页面与 AI get_issue 使用。
 */
public record IssueDetailResponse(IssueRecordResponse issue, List<IssueTimelineEntry> timeline) {
}