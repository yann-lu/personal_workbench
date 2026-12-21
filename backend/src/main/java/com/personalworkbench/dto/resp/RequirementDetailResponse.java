package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;
import java.util.List;

public record RequirementDetailResponse(
        Long taskId,
        Long projectId,
        String projectName,
        String title,
        String requirementUrl,
        String background,
        String goal,
        String acceptance,
        String nextStep,
        String relatedDocs,
        String markdown,
        String localRef,
        String statusOptionId,
        String statusName,
        LocalDateTime updatedAt,
        List<RequirementLinkSummary> linkedIssues,
        List<RequirementLinkSummary> linkedTasks) {
}