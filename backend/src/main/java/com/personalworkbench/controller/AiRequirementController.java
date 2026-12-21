package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.AiRequirementRecordRequest;
import com.personalworkbench.dto.req.AiRequirementUpdateRequest;
import com.personalworkbench.dto.resp.AiRecordRequirementResponse;
import com.personalworkbench.dto.resp.ProjectPickResponse;
import com.personalworkbench.dto.resp.RequirementDetailResponse;
import com.personalworkbench.service.RequirementAiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiRequirementController {
    private final RequirementAiService requirementAiService;

    @GetMapping("/projects")
    public Result<List<ProjectPickResponse>> projects() {
        return Result.ok(requirementAiService.listProjects());
    }

    @PostMapping("/requirements/record")
    public Result<AiRecordRequirementResponse> record(@Valid @RequestBody AiRequirementRecordRequest request) {
        return Result.ok(requirementAiService.recordRequirement(request));
    }

    @PostMapping("/requirements/{taskId}/update")
    public Result<RequirementDetailResponse> update(@PathVariable Long taskId,
            @Valid @RequestBody AiRequirementUpdateRequest request) {
        return Result.ok(requirementAiService.updateRequirement(taskId, request));
    }

    @GetMapping("/requirements/search")
    public Result<List<RequirementDetailResponse>> search(@RequestParam(required = false) String q,
            @RequestParam(required = false) Long projectId) {
        return Result.ok(requirementAiService.searchRequirements(q, projectId));
    }

    @GetMapping("/requirements/{taskId}")
    public Result<RequirementDetailResponse> get(@PathVariable Long taskId) {
        return Result.ok(requirementAiService.getRequirement(taskId));
    }
}