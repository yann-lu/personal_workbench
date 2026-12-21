package com.personalworkbench.dto.req;

import jakarta.validation.constraints.Size;

/**
 * 网页编辑需求模板字段。
 */
public record RequirementUpdateRequest(
        @Size(max = 128) String title,
        String background,
        String goal,
        String acceptance,
        @Size(max = 512) String nextStep,
        String relatedDocs,
        String externalUrl,
        String localRef,
        @Size(max = 64) String statusOptionId) {
}