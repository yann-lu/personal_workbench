package com.personalworkbench.dto.req;

import jakarta.validation.constraints.Size;

public record AiRequirementRecordRequest(
        @Size(max = 64) String idempotencyKey,
        @Size(max = 128) String title,
        @Size(max = 512) String requirementUrl,
        String background,
        String goal,
        String acceptance,
        @Size(max = 512) String nextStep,
        String relatedDocs,
        Long projectId,
        @Size(max = 128) String projectName,
        @Size(max = 64) String statusOptionId,
        String localRef) {
}