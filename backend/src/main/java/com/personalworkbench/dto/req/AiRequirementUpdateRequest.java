package com.personalworkbench.dto.req;

import jakarta.validation.constraints.Size;

public record AiRequirementUpdateRequest(
        @Size(max = 128) String title,
        @Size(max = 512) String requirementUrl,
        String background,
        String goal,
        String acceptance,
        @Size(max = 512) String nextStep,
        String relatedDocs,
        @Size(max = 64) String statusOptionId,
        String localRef) {
}