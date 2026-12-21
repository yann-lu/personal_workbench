package com.personalworkbench.controller;

import com.personalworkbench.common.PageResult;
import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.IssueRecordRequest;
import com.personalworkbench.dto.req.RequirementRequest;
import com.personalworkbench.dto.req.RequirementUpdateRequest;
import com.personalworkbench.dto.req.ResourceLinkRequest;
import com.personalworkbench.dto.resp.IssueDetailResponse;
import com.personalworkbench.dto.resp.IssueRecordResponse;
import com.personalworkbench.dto.resp.RequirementResponse;
import com.personalworkbench.dto.resp.ResourceLinkResponse;
import com.personalworkbench.dto.resp.SearchHitResponse;
import com.personalworkbench.dto.resp.RequirementDetailResponse;
import com.personalworkbench.service.IssueAiService;
import com.personalworkbench.service.RequirementAiService;
import com.personalworkbench.service.WorkbenchExtensionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * @author luyan
 * @classname WorkbenchExtensionController
 * @description 工作台扩展的云端结构化数据接口
 * @since 2026-12-19
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class WorkbenchExtensionController {
    private final WorkbenchExtensionService service;
    private final IssueAiService issueAiService;
    private final RequirementAiService requirementAiService;

    @GetMapping("/requirements")
    public Result<?> requirements(@RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        if (page != null || size != null) {
            int resolvedPage = page == null || page < 1 ? 1 : page;
            int resolvedSize = size == null || size < 1 ? 20 : size;
            return Result.ok(service.listRequirementsPage(projectId, q, resolvedPage, resolvedSize));
        }
        return Result.ok(service.listRequirements());
    }

    @GetMapping("/requirements/{taskId}")
    public Result<RequirementDetailResponse> requirementDetail(@PathVariable Long taskId) {
        return Result.ok(requirementAiService.getRequirement(taskId));
    }

    @PostMapping("/requirements")
    public Result<RequirementResponse> createRequirement(@Valid @RequestBody RequirementRequest request) {
        return Result.ok(service.createRequirement(request));
    }

    @PutMapping("/requirements/{taskId}")
    public Result<RequirementResponse> updateRequirement(@PathVariable Long taskId,
            @RequestBody RequirementUpdateRequest request) {
        return Result.ok(service.updateRequirement(taskId, request));
    }

    @GetMapping("/issues")
    public Result<?> issues(@RequestParam(required = false) String systemName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        if (page != null || size != null) {
            int resolvedPage = page == null || page < 1 ? 1 : page;
            int resolvedSize = size == null || size < 1 ? 20 : size;
            PageResult<IssueRecordResponse> paged = service.listIssuesPage(systemName, status, from, to, taskId,
                    resolvedPage, resolvedSize);
            return Result.ok(paged);
        }
        return Result.ok(service.listIssues(systemName, status, from, to, taskId));
    }

    @GetMapping("/issues/{id}")
    public Result<IssueDetailResponse> issue(@PathVariable Long id) {
        return Result.ok(issueAiService.getIssue(id));
    }

    @PostMapping("/issues")
    public Result<IssueRecordResponse> createIssue(@Valid @RequestBody IssueRecordRequest request) {
        return Result.ok(service.createIssue(request));
    }

    @PutMapping("/issues/{id}")
    public Result<IssueRecordResponse> updateIssue(@PathVariable Long id,
            @Valid @RequestBody IssueRecordRequest request) {
        return Result.ok(service.updateIssue(id, request));
    }

    @PostMapping("/issues/{id}/delete")
    public Result<Void> deleteIssue(@PathVariable Long id) {
        service.deleteIssue(id);
        return Result.ok();
    }

    @GetMapping("/resources")
    public Result<List<ResourceLinkResponse>> resources() {
        return Result.ok(service.listResources());
    }

    @PostMapping("/resources")
    public Result<ResourceLinkResponse> createResource(@Valid @RequestBody ResourceLinkRequest request) {
        return Result.ok(service.createResource(request));
    }

    @PutMapping("/resources/{id}")
    public Result<ResourceLinkResponse> updateResource(@PathVariable Long id,
            @Valid @RequestBody ResourceLinkRequest request) {
        return Result.ok(service.updateResource(id, request));
    }

    @PostMapping("/resources/{id}/delete")
    public Result<Void> deleteResource(@PathVariable Long id) {
        service.deleteResource(id);
        return Result.ok();
    }

    @GetMapping("/search")
    public Result<List<SearchHitResponse>> search(@RequestParam String q) {
        return Result.ok(service.search(q));
    }
}
