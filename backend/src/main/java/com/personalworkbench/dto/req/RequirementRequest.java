package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @author luyan
 * @classname RequirementRequest
 * @description 基于现有任务创建需求模板的参数
 * @since 2026-12-19
 */
public record RequirementRequest(@NotNull Long projectId,
                                 @NotBlank @Size(max = 128) String title,
                                 String background,
                                 String goal,
                                 String acceptance,
                                 @Size(max = 512) String nextStep,
                                 String relatedDocs,
                                 String externalUrl,
                                 String localRef,
                                 @Size(max = 64) String statusOptionId) {

    public RequirementRequest(Long projectId, String title, String background, String goal,
                              String acceptance, String nextStep, String relatedDocs,
                              String externalUrl, String localRef) {
        this(projectId, title, background, goal, acceptance, nextStep, relatedDocs, externalUrl, localRef, null);
    }
}
