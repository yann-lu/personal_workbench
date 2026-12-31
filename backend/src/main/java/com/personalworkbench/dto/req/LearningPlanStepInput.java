package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 学习计划步骤输入。
 *
 * @author luyan
 */
public record LearningPlanStepInput(
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 1000) String action,
        @NotBlank @Size(max = 600) String acceptance) {
}
