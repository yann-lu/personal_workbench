package com.personalworkbench.dto.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 用户确认保存的学习计划。
 *
 * @author luyan
 */
public record LearningPlanSaveRequest(
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 1000) String goal,
        @Size(max = 500) String summary,
        @Size(max = 300) String base,
        @Min(5) @Max(240) Integer dailyMinutes,
        @Size(max = 128) String model,
        @NotNull @Size(min = 1, max = 8) List<@Valid LearningPlanStepInput> steps) {
}
