package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.AiIssueRecordRequest;
import com.personalworkbench.dto.req.AiIssueUpdateRequest;
import com.personalworkbench.dto.resp.AiRecordIssueResponse;
import com.personalworkbench.dto.resp.IssueDetailResponse;
import com.personalworkbench.service.IssueAiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * AI 助手问题写入与查询 API（MCP / CLI 共用）。
 */
@RestController
@RequestMapping("/api/ai/issues")
@RequiredArgsConstructor
public class AiIssueController {
    private final IssueAiService issueAiService;

    @PostMapping("/record")
    public Result<AiRecordIssueResponse> record(@Valid @RequestBody AiIssueRecordRequest request) {
        return Result.ok(issueAiService.recordIssue(request));
    }

    @PostMapping("/{id}/update")
    public Result<IssueDetailResponse> update(@PathVariable Long id,
            @Valid @RequestBody AiIssueUpdateRequest request) {
        return Result.ok(issueAiService.updateIssue(id, request));
    }

    @GetMapping("/search")
    public Result<List<IssueDetailResponse>> search(@RequestParam(required = false) String q,
            @RequestParam(required = false) String systemName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long taskId) {
        return Result.ok(issueAiService.searchIssues(q, systemName, status, from, to, taskId));
    }

    @GetMapping("/{id}")
    public Result<IssueDetailResponse> get(@PathVariable Long id) {
        return Result.ok(issueAiService.getIssue(id));
    }
}